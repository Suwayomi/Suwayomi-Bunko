use crate::core::flow::{Flow, StreamFlow};
use crate::domain::download::model::download_status::DownloadStatus;
use crate::domain::download::model::download_updates::DownloadUpdates;

pub trait DownloadRepository: Send + Sync {
    fn start_downloading(&self) -> Flow<'_, ()>;

    fn stop_downloading(&self) -> Flow<'_, ()>;

    fn clear_download_queue(&self) -> Flow<'_, ()>;

    fn queue_chapter_download(&self, chapter_id: i64) -> Flow<'_, ()>;

    fn stop_chapter_download(&self, chapter_id: i64) -> Flow<'_, ()>;

    fn reorder_chapter_download(&self, chapter_id: i64, to: i32) -> Flow<'_, ()>;

    fn batch_download(&self, chapter_ids: Vec<i64>) -> Flow<'_, ()>;

    fn download_subscription(&self) -> StreamFlow<'_, DownloadUpdates>;

    fn download_status(&self) -> Flow<'_, DownloadStatus>;
}
