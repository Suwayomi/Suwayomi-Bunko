use super::download_chapter::DownloadQueueItem;
use super::downloader_status::DownloaderState;

#[derive(Debug, Clone, PartialEq)]
pub struct DownloadStatus {
    pub status: DownloaderState,
    pub queue: Vec<DownloadQueueItem>,
}
