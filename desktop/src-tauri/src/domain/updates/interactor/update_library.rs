use crate::core::flow::forward_interactor;
use crate::domain::updates::service::updates_repository::UpdatesRepository;

forward_interactor! {
    UpdateLibrary(updates_repository: UpdatesRepository)
    fn() -> () = update_library(),
    "Failed to update library"
}
