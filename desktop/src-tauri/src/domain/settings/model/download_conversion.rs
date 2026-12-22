use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct DownloadConversion {
    pub compression_level: Option<f64>,
    pub mime_type: String,
    pub target: String,
}
