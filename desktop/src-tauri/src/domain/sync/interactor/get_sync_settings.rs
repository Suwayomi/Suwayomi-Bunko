use crate::core::flow::forward_interactor;
use crate::domain::sync::model::sync_settings::SyncSettings;
use crate::domain::sync::service::sync_repository::SyncRepository;

forward_interactor! {
    GetSyncSettings(sync_repository: SyncRepository)
    fn() -> SyncSettings = get_settings(),
    "Failed to get the sync settings"
}
