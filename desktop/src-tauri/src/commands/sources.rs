use tauri::State;

use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::model::source::Source;
use crate::domain::source::model::source_filter::SourceFilter;
use crate::domain::source::model::source_preference::SourcePreference;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_source_list(services: State<'_, ManagedServices>) -> AppResult<Vec<Source>> {
    services.domain.get_source_list.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn get_source(services: State<'_, ManagedServices>, source_id: String) -> AppResult<Source> {
    services.domain.get_source.r#await(&source_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_popular_manga(services: State<'_, ManagedServices>, source_id: String, page: i32) -> AppResult<MangaPage> {
    services.domain.get_popular_manga.r#await(&source_id, page).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_latest_manga(services: State<'_, ManagedServices>, source_id: String, page: i32) -> AppResult<MangaPage> {
    services.domain.get_latest_manga.r#await(&source_id, page).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_search_manga(
    services: State<'_, ManagedServices>,
    source_id: String,
    page: i32,
    search_term: Option<String>,
    filters: Option<Vec<SourceFilter>>,
) -> AppResult<MangaPage> {
    services.domain.get_search_manga.r#await(&source_id, page, search_term.as_deref(), filters).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_filter_list(services: State<'_, ManagedServices>, source_id: String) -> AppResult<Vec<SourceFilter>> {
    services.domain.get_filter_list.r#await(&source_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_source_settings(services: State<'_, ManagedServices>, source_id: String) -> AppResult<Vec<SourcePreference>> {
    services.domain.get_source_settings.r#await(&source_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn set_source_setting(services: State<'_, ManagedServices>, source_id: String, source_preference: SourcePreference) -> AppResult<()> {
    services.domain.set_source_setting.r#await(&source_id, source_preference).await
}
