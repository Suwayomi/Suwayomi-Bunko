use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    ReorderChapterDownload(download_repository: DownloadRepository)
    fn(chapter_id: i64, to: i32) -> () = reorder_chapter_download(chapter_id, to),
    "Failed to reorder chapter download for {chapter_id} to {to}"
}
