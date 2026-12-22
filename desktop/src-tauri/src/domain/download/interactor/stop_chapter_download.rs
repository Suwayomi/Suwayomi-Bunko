use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    StopChapterDownload(download_repository: DownloadRepository)
    fn(chapter_id: i64) -> () = stop_chapter_download(chapter_id),
    "Failed to stop the download of chapter {chapter_id}"
}
