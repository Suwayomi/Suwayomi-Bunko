use tauri::State;

use crate::domain::sync::model::sync_settings::{SyncSettings, SyncSettingsChange};
use crate::domain::sync::model::sync_status::{StartSyncResult, ServerSyncStatus};
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_sync_settings(services: State<'_, ManagedServices>) -> AppResult<SyncSettings> {
    services.domain.get_sync_settings.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn set_sync_settings(services: State<'_, ManagedServices>, change: SyncSettingsChange) -> AppResult<SyncSettings> {
    services.domain.set_sync_settings.r#await(change).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_sync_status(services: State<'_, ManagedServices>) -> AppResult<Option<ServerSyncStatus>> {
    services.domain.get_sync_status.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn start_sync(services: State<'_, ManagedServices>) -> AppResult<StartSyncResult> {
    services.domain.start_sync.r#await().await
}
