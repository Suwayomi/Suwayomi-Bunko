use serde::Serialize;
use tauri::State;

use crate::domain::updates::interactor::update_checker::{Update, UpdateChecker, VERSION};
use crate::error::AppResult;
use crate::ManagedServices;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct AboutApp {
    pub version: &'static str,
    pub debug: bool,
    pub release_url: String,
    pub github_url: String,
    pub debug_info: String,
}

#[tauri::command]
#[specta::specta]
pub fn about_app() -> AboutApp {
    let debug = cfg!(debug_assertions);
    let debug_info = format!(
        "App version: {VERSION} ({})\nOS: {} ({}, {})\nWebView: {}",
        if debug { "Debug" } else { "Standard" },
        std::env::consts::OS,
        std::env::consts::FAMILY,
        std::env::consts::ARCH,
        tauri::webview_version().unwrap_or_else(|_| "unknown".to_owned()),
    );
    AboutApp { version: VERSION, debug, release_url: UpdateChecker::release_url(), github_url: UpdateChecker::repo_url(), debug_info }
}

#[tauri::command]
#[specta::specta]
pub async fn check_for_updates(services: State<'_, ManagedServices>) -> AppResult<Update> {
    let update = services.domain.update_checker.r#await(true).await?;
    Ok(update.unwrap_or(Update::NoUpdatesFound))
}
