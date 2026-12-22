use serde::Serialize;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
pub enum ServerSyncState {
    Started,
    CreatingBackup,
    Downloading,
    Merging,
    Uploading,
    Restoring,
    Success,
    Error,
    Unknown,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
pub struct ServerSyncStatus {
    pub state: ServerSyncState,
    pub running: bool,
    pub start_date: i64,
    pub end_date: Option<i64>,
    pub error_message: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
pub enum StartSyncResult {
    Success,
    SyncInProgress,
    SyncDisabled,
    Unknown,
}
