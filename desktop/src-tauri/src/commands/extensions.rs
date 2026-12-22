use std::path::PathBuf;

use tauri::State;

use crate::domain::extension::model::extension::Extension;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_extension_list(services: State<'_, ManagedServices>) -> AppResult<Vec<Extension>> {
    services.domain.get_extension_list.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn install_extension(services: State<'_, ManagedServices>, extension: Extension) -> AppResult<()> {
    services.domain.install_extension.r#await(&extension).await
}

#[tauri::command]
#[specta::specta]
pub async fn update_extension(services: State<'_, ManagedServices>, extension: Extension) -> AppResult<()> {
    services.domain.update_extension.r#await(&extension).await
}

#[tauri::command]
#[specta::specta]
pub async fn uninstall_extension(services: State<'_, ManagedServices>, extension: Extension) -> AppResult<()> {
    services.domain.uninstall_extension.r#await(&extension).await
}

#[tauri::command]
#[specta::specta]
pub async fn install_extension_file(services: State<'_, ManagedServices>, path: PathBuf) -> AppResult<()> {
    services.domain.install_extension_file.r#await(&path).await
}
