use crate::core::flow::forward_interactor;
use crate::domain::download::service::download_repository::DownloadRepository;

forward_interactor! {
    ClearDownloadQueue(download_repository: DownloadRepository)
    fn() -> () = clear_download_queue(),
    "Failed to clear the download queue"
}
