use serde::Serialize;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
pub struct BackupValidationResult {
    pub missing_sources: Vec<String>,
    pub missing_trackers: Vec<String>,
}
