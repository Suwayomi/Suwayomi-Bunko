use crate::core::flow::forward_interactor;
use crate::domain::sync::model::sync_status::StartSyncResult;
use crate::domain::sync::service::sync_repository::SyncRepository;

forward_interactor! {
    StartSync(sync_repository: SyncRepository)
    fn() -> StartSyncResult = start(),
    "Failed to start a sync"
}
