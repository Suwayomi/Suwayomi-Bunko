use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    StartDownloading(download_repository: DownloadRepository)
    fn() -> () = start_downloading(),
    "Failed to start the downloader"
}
