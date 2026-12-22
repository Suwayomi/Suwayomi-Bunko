use crate::core::flow::Flow;
use crate::domain::sync::model::sync_settings::{SyncSettings, SyncSettingsChange};
use crate::domain::sync::model::sync_status::{StartSyncResult, ServerSyncStatus};

pub trait SyncRepository: Send + Sync {
    fn get_settings(&self) -> Flow<'_, SyncSettings>;

    fn set_settings(&self, change: SyncSettingsChange) -> Flow<'_, SyncSettings>;

    fn last_status(&self) -> Flow<'_, Option<ServerSyncStatus>>;

    fn start(&self) -> Flow<'_, StartSyncResult>;
}
