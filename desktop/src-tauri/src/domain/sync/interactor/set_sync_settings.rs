use crate::core::flow::forward_interactor;
use crate::domain::sync::model::sync_settings::{SyncSettings, SyncSettingsChange};
use crate::domain::sync::service::sync_repository::SyncRepository;

forward_interactor! {
    SetSyncSettings(sync_repository: SyncRepository)
    fn(change: SyncSettingsChange) -> SyncSettings = set_settings(change),
    "Failed to save the sync settings"
}
