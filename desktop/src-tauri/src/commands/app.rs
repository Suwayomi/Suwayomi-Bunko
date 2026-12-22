use std::collections::BTreeMap;

use serde::Serialize;
use tauri::{AppHandle, State};
use tauri_plugin_opener::OpenerExt;

use crate::core::secrets::SecretBackend;
use crate::events::SettingsChanged;
use crate::state::{AppSettings, SettingsPatch};
use crate::error::{AppError, AppResult};
use crate::domain::download::service::download_service::DownloadServiceState;
use crate::domain::library::service::library_update_service::LibraryUpdateState;
use crate::domain::offline::offline_chapters::OfflineStates;
use crate::domain::reader::reader_progress_sync::SyncStatus;
use crate::ManagedServices;

#[derive(Debug, Serialize, specta::Type)]
pub struct AppBootstrapState {
    pub version: &'static str,
    pub settings: AppSettings,
    pub server_configured: bool,
    pub offline: bool,
    pub platform: &'static str,
    pub secret_backend: SecretBackend,
    pub sync_status: SyncStatus,
    pub language: String,
    pub strings: BTreeMap<String, String>,
    pub downloads: DownloadServiceState,
    pub offline_chapters: OfflineStates,
    pub library_updates: LibraryUpdateState,
}

#[tauri::command]
#[specta::specta]
pub async fn get_state(services: State<'_, ManagedServices>) -> AppResult<AppBootstrapState> {
    let settings = services.state.settings.read().await.clone();
    let (language, strings) = super::locale::ui_strings(&services).await;
    Ok(AppBootstrapState {
        version: env!("CARGO_PKG_VERSION"),
        server_configured: services.data.server_preferences.server_url().is_some(),
        offline: services.data.server_reachability.is_offline(),
        settings,
        platform: std::env::consts::OS,
        secret_backend: services.secrets.backend(),
        sync_status: services.domain.reader_progress_sync.status(),
        language,
        strings,
        downloads: services.domain.download_service.state(),
        offline_chapters: services.domain.offline_chapters.states(),
        library_updates: services.domain.library_update_service.state(),
    })
}

#[tauri::command]
#[specta::specta]
pub async fn update_settings(services: State<'_, ManagedServices>, changes: SettingsPatch) -> AppResult<AppSettings> {
    if changes.groups().connection {
        return Err(AppError::Validation("Server settings are saved through the connection form".to_owned()));
    }
    save_settings(&services, changes).await
}

pub(crate) async fn save_settings(services: &ManagedServices, changes: SettingsPatch) -> AppResult<AppSettings> {
    let mut settings = services.state.settings.write().await;
    let next = settings.clone().patched(changes);
    if next == *settings {
        return Ok(next);
    }
    crate::core::prefs::save(services.state.paths.settings_path.clone(), &next).await?;
    *settings = next.clone();
    drop(settings);
    services.data.ui_preferences.update(&next);
    services.domain.download_preferences.update(&next);
    services.domain.update_preferences.update(&next);
    services.domain.discord_preferences.update(&next);
    services.domain.ui_text.update(&next);
    services.images.set_limits(next.cache_limits());
    let server = services.data.server_settings_changed(&next);
    if matches!(server, Ok(true)) {
        services.domain.server_subscriptions.restart_all();
    }
    services.state.events.publish(SettingsChanged(Box::new(next.clone())));
    server.map(|_| next)
}

#[tauri::command]
#[specta::specta]
pub async fn open_url(app: AppHandle, url: String) -> AppResult<()> {
    let parsed = url::Url::parse(&url)?;
    if !matches!(parsed.scheme(), "http" | "https") {
        return Err(AppError::Validation("Only web links can be opened".to_owned()));
    }
    app.opener()
        .open_url(parsed.as_str(), None::<&str>)
        .map_err(|e| AppError::Platform(format!("Could not open the browser: {e}")))
}

#[tauri::command]
#[specta::specta]
pub async fn reveal_log(app: AppHandle) -> AppResult<()> {
    let path = crate::core::logfile::log_path().ok_or_else(|| AppError::NotFound("log file".to_owned()))?;
    app.opener()
        .reveal_item_in_dir(path)
        .map_err(|e| AppError::Platform(format!("Could not open the file manager: {e}")))
}

#[tauri::command]
#[specta::specta]
pub async fn toggle_fullscreen(window: tauri::WebviewWindow) -> AppResult<bool> {
    let next = !window.is_fullscreen()?;
    window.set_fullscreen(next)?;
    Ok(next)
}

#[tauri::command]
#[specta::specta]
pub async fn exit_app(window: tauri::WebviewWindow) -> AppResult<()> {
    window.destroy()?;
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub async fn leave_fullscreen(window: tauri::WebviewWindow) -> AppResult<()> {
    if window.is_fullscreen()? {
        window.set_fullscreen(false)?;
    }
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub fn custom_theme_tokens(preset: crate::core::theme::ThemePreset, dark: bool, pure_black: bool, colors: crate::core::theme::CustomColors) -> Vec<(String, String)> {
    let scheme = if dark { crate::core::theme::Scheme::Dark } else { crate::core::theme::Scheme::Light };
    crate::core::theme::custom_tokens(preset, scheme, dark && pure_black, &colors)
}

#[tauri::command]
#[specta::specta]
pub fn color_presets(selected: String) -> Vec<crate::core::swatches::Swatch> {
    crate::core::swatches::presets(&selected)
}

#[tauri::command]
#[specta::specta]
pub fn color_shades(seed: String) -> Vec<crate::core::swatches::Swatch> {
    crate::core::swatches::shades(&seed)
}
