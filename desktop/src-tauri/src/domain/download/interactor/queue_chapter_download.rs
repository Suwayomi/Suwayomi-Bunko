use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    QueueChapterDownload(download_repository: DownloadRepository)
    fn(chapter_id: i64) -> () = queue_chapter_download(chapter_id),
    "Failed to queue chapter {chapter_id} for a download"
}
