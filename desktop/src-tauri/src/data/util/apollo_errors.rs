use serde::de::DeserializeOwned;

use crate::domain::server::connection_error::{looks_unauthorized, ConnectionError};
use crate::error::{AppError, AppResult};

#[derive(Debug)]
pub enum ApolloException {
    Network(AppError),
    Http(u16),
    WebSocketClosed(u16, String),
    Other(AppError),
}

pub const AUTH_WS_CLOSE_CODES: [u16; 2] = [4401, 4403];

impl ApolloException {
    pub fn of(err: AppError) -> Self {
        if err.is_network() {
            Self::Network(err)
        } else {
            Self::Other(err)
        }
    }

    pub fn message(&self) -> String {
        match self {
            Self::Network(err) | Self::Other(err) => err.to_string(),
            Self::Http(status) => format!("The server answered {status}"),
            Self::WebSocketClosed(code, reason) if reason.is_empty() => format!("The server closed the live connection ({code})"),
            Self::WebSocketClosed(code, reason) => format!("The server closed the live connection ({code} {reason})"),
        }
    }

    fn into_error(self) -> AppError {
        match self {
            Self::Network(err) | Self::Other(err) => err,
            Self::Http(status @ (401 | 403)) => {
                AppError::connection(ConnectionError::Unauthorized, format!("The server answered {status}"))
            }
            Self::Http(status @ 404) => AppError::connection(ConnectionError::NotSuwayomi, format!("The server answered {status}")),
            Self::Http(status) => AppError::Status(status),
            Self::WebSocketClosed(code, reason) => {
                let kind = if AUTH_WS_CLOSE_CODES.contains(&code) { ConnectionError::Unauthorized } else { ConnectionError::Unreachable };
                AppError::connection(kind, Self::WebSocketClosed(code, reason).message())
            }
        }
    }
}

pub trait Answered<T> {
    fn answered(self, action: &str) -> AppResult<T>;
}

impl<T> Answered<T> for Option<T> {
    fn answered(self, action: &str) -> AppResult<T> {
        self.ok_or_else(|| AppError::Server(format!("The server did not {action}")))
    }
}

#[derive(Debug)]
pub struct ApolloResponse {
    pub data: Option<Box<serde_json::value::RawValue>>,
    pub errors: Vec<String>,
    pub exception: Option<ApolloException>,
}

impl ApolloResponse {
    pub fn failed(exception: ApolloException) -> Self {
        Self { data: None, errors: Vec::new(), exception: Some(exception) }
    }

    fn server_error(raw: &str) -> String {
        let head = raw.split("\r\n\r\n").next().unwrap_or(raw);
        let head = head.split("\n\tat ").next().unwrap_or(head).trim();
        let head = match head.strip_prefix("Exception while fetching data (") {
            Some(rest) => rest.split_once(") : ").map_or(rest, |(_, message)| message),
            None => head,
        };
        let message = head.lines().next().unwrap_or(head).trim();
        if message != "null" {
            return message.to_owned();
        }
        let cause = raw.split("\r\n\r\n").nth(1).and_then(|trace| trace.lines().next()).map(str::trim).unwrap_or_default();
        match cause.split_once(": ") {
            Some((_, detail)) if !detail.trim().is_empty() && detail.trim() != "null" => detail.trim().to_owned(),
            _ => cause.split(':').next().and_then(|class| class.rsplit('.').next()).filter(|c| !c.is_empty()).unwrap_or(message).to_owned(),
        }
    }

    pub fn data_or_rejected<D: DeserializeOwned>(self) -> AppResult<D> {
        if let Some(exception) = self.exception {
            return Err(exception.into_error());
        }
        if !self.errors.is_empty() {
            let message = self.errors.iter().map(|e| Self::server_error(e)).collect::<Vec<_>>().join("\n");
            if self.errors.iter().any(|e| looks_unauthorized(e)) {
                return Err(AppError::connection(ConnectionError::Unauthorized, message));
            }
            return Err(AppError::Rejected(message));
        }
        let data = self.data.ok_or_else(|| AppError::Server("The server sent no data".to_owned()))?;
        serde_json::from_str(data.get()).map_err(|e| AppError::Server(format!("The server sent data this app cannot read: {e}")))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn server_error_drops_the_wrapper_and_the_stack_trace() {
        let raw = "Exception while fetching data (/installExternalExtension) : zip END header not found\r\n\r\njava.util.zip.ZipException: zip END header not found\n\tat java.base/java.util.zip.ZipFile$Source.findEND(ZipFile.java:1706)\n";
        assert_eq!(ApolloResponse::server_error(raw), "zip END header not found");
        assert_eq!(ApolloResponse::server_error("Unauthorized"), "Unauthorized");
        assert_eq!(ApolloResponse::server_error("first line\nsecond line"), "first line");
        let unnamed = "Exception while fetching data (/validateBackup) : null\r\n\r\njava.util.zip.ZipException: Not in GZIP format\n\tat x\n";
        assert_eq!(ApolloResponse::server_error(unnamed), "Not in GZIP format");
        let bare = "Exception while fetching data (/validateBackup) : null\r\n\r\njava.lang.NullPointerException\n\tat x\n";
        assert_eq!(ApolloResponse::server_error(bare), "NullPointerException");
        assert_eq!(ApolloResponse::server_error("Exception while fetching data (/x) : null"), "null");
    }

    #[test]
    fn only_graphql_errors_are_a_rejection() {
        let answer = |data: Option<&str>, errors: &[&str]| ApolloResponse {
            data: data.map(|d| serde_json::value::RawValue::from_string(d.to_owned()).unwrap()),
            errors: errors.iter().map(|e| (*e).to_owned()).collect(),
            exception: None,
        };
        let rejected = answer(None, &["Exception while fetching data (/updateChapter) : chapter gone"]).data_or_rejected::<serde_json::Value>();
        assert!(matches!(rejected, Err(AppError::Rejected(text)) if text == "chapter gone"));
        let unauthorized = answer(None, &["Unauthorized"]).data_or_rejected::<serde_json::Value>().unwrap_err();
        assert_eq!(unauthorized.connection_error(), Some(ConnectionError::Unauthorized));
        assert!(matches!(answer(None, &[]).data_or_rejected::<serde_json::Value>(), Err(AppError::Server(_))));
        assert!(matches!(answer(Some("[1]"), &[]).data_or_rejected::<String>(), Err(AppError::Server(_))));
    }
}
