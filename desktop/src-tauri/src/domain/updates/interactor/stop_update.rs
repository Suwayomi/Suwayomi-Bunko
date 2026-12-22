use crate::core::flow::forward_interactor;
use crate::domain::updates::service::updates_repository::UpdatesRepository;

forward_interactor! {
    StopUpdate(updates_repository: UpdatesRepository)
    fn() -> () = stop_update(),
    "Failed to stop the library update"
}
