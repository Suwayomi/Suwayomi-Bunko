use serde::Serialize;
use thiserror::Error;

use crate::domain::server::connection_error::{classify, describe, ConnectionError};

pub type AppResult<T> = Result<T, AppError>;

#[derive(Debug, Error)]
pub enum AppError {
    #[error("I/O error: {0}")]
    Io(#[from] std::io::Error),

    #[error("JSON error: {0}")]
    Json(#[from] serde_json::Error),

    #[error("Keyring error: {0}")]
    Keyring(#[from] keyring::Error),

    #[error("Tauri error: {0}")]
    Tauri(#[from] tauri::Error),

    #[error("Image error: {0}")]
    Image(#[from] image::ImageError),

    #[error("{detail}")]
    Connection { kind: ConnectionError, detail: String, connect_timeout: bool },

    #[error("{0}")]
    Server(String),

    #[error("{0}")]
    Rejected(String),

    #[error("The server answered {0}")]
    Status(u16),

    #[error("Response exceeds {0} bytes")]
    TooLarge(u64),

    #[error("{0}")]
    Validation(String),

    #[error("Not found: {0}")]
    NotFound(String),

    #[error("{0}")]
    Platform(String),
    #[error("{detail}")]
    TrackerSessionExpired { tracker_id: i32, detail: String },
}

impl AppError {
    pub fn connection(kind: ConnectionError, detail: impl Into<String>) -> Self {
        Self::Connection { kind, detail: detail.into(), connect_timeout: false }
    }

    pub fn connection_error(&self) -> Option<ConnectionError> {
        match self {
            Self::Connection { kind, .. } => Some(*kind),
            _ => None,
        }
    }

    pub fn is_network(&self) -> bool {
        self.connection_error().is_some_and(ConnectionError::is_network)
    }

    pub fn is_connect_timeout(&self) -> bool {
        matches!(self, Self::Connection { connect_timeout: true, .. })
    }

    pub fn copied(&self) -> Self {
        match self {
            Self::Connection { kind, detail, connect_timeout } => {
                Self::Connection { kind: *kind, detail: detail.clone(), connect_timeout: *connect_timeout }
            }
            Self::Server(text) => Self::Server(text.clone()),
            Self::Rejected(text) => Self::Rejected(text.clone()),
            Self::Status(code) => Self::Status(*code),
            Self::TooLarge(limit) => Self::TooLarge(*limit),
            Self::Validation(text) => Self::Validation(text.clone()),
            Self::NotFound(text) => Self::NotFound(text.clone()),
            Self::Platform(text) => Self::Platform(text.clone()),
            Self::TrackerSessionExpired { tracker_id, detail } => Self::TrackerSessionExpired { tracker_id: *tracker_id, detail: detail.clone() },
            Self::Io(_) | Self::Json(_) | Self::Keyring(_) | Self::Tauri(_) | Self::Image(_) => Self::Server(self.to_string()),
        }
    }
}

impl From<reqwest::Error> for AppError {
    fn from(err: reqwest::Error) -> Self {
        let classified = classify(&err);
        let detail = describe(&err, classified);
        match (classified.kind, err.status()) {
            (Some(kind), _) => Self::Connection { kind, detail, connect_timeout: classified.connect_timeout },
            (None, Some(status)) => Self::Status(status.as_u16()),
            (None, None) => Self::Server(detail),
        }
    }
}

impl From<url::ParseError> for AppError {
    fn from(err: url::ParseError) -> Self {
        Self::Validation(format!("Invalid address: {err}"))
    }
}

pub fn error_chain(err: &(dyn std::error::Error + 'static)) -> String {
    let mut parts = vec![err.to_string()];
    let mut source = err.source();
    while let Some(next) = source {
        let text = next.to_string();
        if !parts.iter().any(|p| p.contains(&text)) {
            parts.push(text);
        }
        source = next.source();
    }
    parts.join(": ")
}


#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
pub enum ErrorKind {
    Connection,
    Server,
    Validation,
    NotFound,
    Platform,
    TrackerSession,
    Internal,
}

#[derive(Debug, Serialize, specta::Type)]
#[serde(rename = "AppError")]
pub struct ErrorPayload {
    pub kind: ErrorKind,
    pub message: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub connection: Option<ConnectionError>,
}

impl AppError {
    pub fn kind(&self) -> ErrorKind {
        match self {
            Self::Connection { .. } => ErrorKind::Connection,
            Self::Server(_) | Self::Rejected(_) | Self::Status(_) | Self::TooLarge(_) => ErrorKind::Server,
            Self::Validation(_) => ErrorKind::Validation,
            Self::NotFound(_) => ErrorKind::NotFound,
            Self::Platform(_) | Self::Keyring(_) => ErrorKind::Platform,
            Self::TrackerSessionExpired { .. } => ErrorKind::TrackerSession,
            Self::Io(_) | Self::Json(_) | Self::Tauri(_) | Self::Image(_) => ErrorKind::Internal,
        }
    }

    pub fn payload(&self) -> ErrorPayload {
        ErrorPayload {
            kind: self.kind(),
            message: self.to_string(),
            connection: self.connection_error(),
        }
    }
}

impl Serialize for AppError {
    fn serialize<S>(&self, serializer: S) -> Result<S::Ok, S::Error>
    where
        S: serde::Serializer,
    {
        self.payload().serialize(serializer)
    }
}

impl specta::Type for AppError {
    fn definition(types: &mut specta::Types) -> specta::datatype::DataType {
        <ErrorPayload as specta::Type>::definition(types)
    }
}
