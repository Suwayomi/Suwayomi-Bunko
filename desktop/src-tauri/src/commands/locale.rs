use std::collections::BTreeMap;
use std::sync::Arc;

use tauri::State;

use crate::core::blocking::blocking;
use crate::core::locale::{self, LanguageMeta};
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn ui_language(
    services: State<'_, ManagedServices>,
) -> AppResult<String> {
    resolved_ui_language(&services).await
}

pub(crate) async fn resolved_ui_language(services: &ManagedServices) -> AppResult<String> {
    let ui_text = Arc::clone(&services.domain.ui_text);
    blocking(move || ui_text.code()).await
}

pub(crate) async fn ui_strings(services: &ManagedServices) -> (String, BTreeMap<String, String>) {
    let Ok(code) = resolved_ui_language(services).await else {
        return (locale::SOURCE_LANGUAGE.to_owned(), BTreeMap::new());
    };
    let dir = user_locale_dir(services);
    let lookup = code.clone();
    let strings = blocking(move || locale::strings(&lookup, Some(&dir))).await.unwrap_or_default();
    (code, strings)
}

#[tauri::command]
#[specta::specta]
pub fn system_language() -> AppResult<String> {
    Ok(locale::system_language())
}

#[tauri::command]
#[specta::specta]
pub async fn languages(
    services: State<'_, ManagedServices>,
) -> AppResult<Vec<LanguageMeta>> {
    let dir = user_locale_dir(&services);
    blocking(move || locale::languages(Some(&dir))).await
}

#[tauri::command]
#[specta::specta]
pub async fn language_strings(
    services: State<'_, ManagedServices>,
    code: String,
) -> AppResult<BTreeMap<String, String>> {
    let dir = user_locale_dir(&services);
    blocking(move || locale::strings(&code, Some(&dir))).await
}

fn user_locale_dir(services: &ManagedServices) -> std::path::PathBuf {
    services.domain.ui_text.user_dir().to_owned()
}
