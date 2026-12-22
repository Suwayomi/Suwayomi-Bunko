use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    BatchChapterDownload(download_repository: DownloadRepository)
    fn(chapter_ids: &[i64]) -> () = batch_download(chapter_ids.to_vec()),
    "Failed to queue chapters {chapter_ids:?} for a download"
}
