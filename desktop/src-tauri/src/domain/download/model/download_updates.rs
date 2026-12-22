use super::download_chapter::DownloadQueueItem;
use super::download_update::DownloadUpdate;
use super::downloader_status::DownloaderState;

#[derive(Debug, Clone, PartialEq)]
pub struct DownloadUpdates {
    pub initial: Option<Vec<DownloadQueueItem>>,
    pub omitted_updates: bool,
    pub state: DownloaderState,
    pub updates: Option<Vec<DownloadUpdate>>,
}
