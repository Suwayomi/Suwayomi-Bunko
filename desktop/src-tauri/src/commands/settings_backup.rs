use std::path::PathBuf;

use futures_util::StreamExt;
use tauri::ipc::Channel;
use tauri::State;

use crate::core::files::download_to;
use crate::core::budget::MAX_BACKUP_BYTES;
use crate::domain::backup::model::backup_validation_result::BackupValidationResult;
use crate::domain::backup::model::restore_status::RestoreStatus;
use crate::error::{AppError, AppResult};
use crate::ManagedServices;

const EXPORT_FILE: &str = "backup_export.tachibk";

fn export_file(services: &ManagedServices) -> PathBuf {
    services.state.paths.cache_dir.join(EXPORT_FILE)
}

#[tauri::command]
#[specta::specta]
pub async fn validate_backup(services: State<'_, ManagedServices>, path: PathBuf) -> AppResult<BackupValidationResult> {
    services.domain.validate_backup_file.r#await(&path).await
}

#[tauri::command]
#[specta::specta]
pub async fn restore_backup(
    services: State<'_, ManagedServices>,
    path: PathBuf,
    on_status: Channel<RestoreStatus>,
) -> AppResult<RestoreStatus> {
    let mut flow = services.domain.import_backup_file.as_flow(&path);
    let mut last = RestoreStatus::UNKNOWN;
    while let Some(item) = flow.next().await {
        match item {
            Ok((_, status)) => {
                last = status;
                let _ = on_status.send(status);
            }
            Err(err) => {
                tracing::warn!("Failed to import backup {}: {err}", path.display());
                return Err(err);
            }
        }
    }
    services.domain.server_listeners.update_library();
    Ok(last)
}

#[tauri::command]
#[specta::specta]
pub async fn export_backup(services: State<'_, ManagedServices>, on_progress: Channel<Option<f32>>) -> AppResult<String> {
    let (file_name, response) = services.domain.export_backup_file.r#await(true, true).await?;
    let dest = export_file(&services);
    download_to(response, &dest, MAX_BACKUP_BYTES, |progress| {
        let _ = on_progress.send(progress);
    })
    .await
    .inspect_err(|err| tracing::warn!("Error creating backup: {err}"))?;
    Ok(file_name)
}

#[tauri::command]
#[specta::specta]
pub async fn save_backup(services: State<'_, ManagedServices>, target: PathBuf) -> AppResult<()> {
    let source = export_file(&services);
    if !tokio::fs::try_exists(&source).await.unwrap_or(false) {
        return Err(AppError::NotFound("No backup is waiting to be saved".to_owned()));
    }
    tokio::fs::copy(&source, &target).await.inspect_err(|err| tracing::error!("Error moving created backup: {err}"))?;
    let _ = tokio::fs::remove_file(&source).await;
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub async fn discard_backup(services: State<'_, ManagedServices>) -> AppResult<()> {
    let _ = tokio::fs::remove_file(export_file(&services)).await;
    Ok(())
}
