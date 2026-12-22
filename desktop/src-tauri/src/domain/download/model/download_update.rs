use super::download_chapter::DownloadQueueItem;

#[derive(Debug, Clone, PartialEq)]
pub struct DownloadUpdate {
    pub r#type: Option<DownloadUpdateType>,
    pub download: Option<DownloadQueueItem>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DownloadUpdateType {
    Queued,
    Dequeued,
    Paused,
    Stopped,
    Progress,
    Finished,
    Error,
    Position,
}
