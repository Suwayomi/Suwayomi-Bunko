use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    StopDownloading(download_repository: DownloadRepository)
    fn() -> () = stop_downloading(),
    "Failed to stop the downloader"
}
