use crate::core::flow::forward_interactor;
use crate::domain::sync::model::sync_status::ServerSyncStatus;
use crate::domain::sync::service::sync_repository::SyncRepository;

forward_interactor! {
    GetSyncStatus(sync_repository: SyncRepository)
    fn() -> Option<ServerSyncStatus> = last_status(),
    "Failed to get the sync status"
}
