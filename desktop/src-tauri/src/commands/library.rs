use tauri::State;

use crate::domain::category::model::category::Category;
use crate::domain::library::model::library_statistics::LibraryStatistics;
use crate::domain::manga::model::manga::Manga;
use crate::domain::updates::model::manga_and_chapter::MangaAndChapter;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_categories(services: State<'_, ManagedServices>) -> AppResult<Vec<Category>> {
    services.domain.get_categories.r#await(false).await
}

#[tauri::command]
#[specta::specta]
pub async fn create_category(services: State<'_, ManagedServices>, name: String) -> AppResult<Category> {
    services.domain.create_category.r#await(name.trim()).await
}

#[tauri::command]
#[specta::specta]
pub async fn modify_category(services: State<'_, ManagedServices>, category_id: i64, name: String) -> AppResult<()> {
    services.domain.modify_category.r#await(category_id, name.trim()).await
}

#[tauri::command]
#[specta::specta]
pub async fn reorder_category(services: State<'_, ManagedServices>, category_id: i64, position: i32) -> AppResult<Vec<Category>> {
    services.domain.reorder_category.r#await(category_id, position).await
}

#[tauri::command]
#[specta::specta]
pub async fn delete_category(services: State<'_, ManagedServices>, category_id: i64) -> AppResult<()> {
    services.domain.delete_category.r#await(category_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_category_manga(services: State<'_, ManagedServices>, category_id: i64) -> AppResult<Vec<Manga>> {
    services.domain.get_manga_list_from_category.r#await(category_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_last_read_chapter(services: State<'_, ManagedServices>) -> AppResult<Option<MangaAndChapter>> {
    services.domain.get_last_read_chapter.as_flow().await
}

#[tauri::command]
#[specta::specta]
pub async fn update_library(services: State<'_, ManagedServices>) -> AppResult<()> {
    services.domain.update_library.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn stop_update(services: State<'_, ManagedServices>) -> AppResult<()> {
    services.domain.stop_update.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn update_category(services: State<'_, ManagedServices>, category_id: i64) -> AppResult<()> {
    services.domain.update_category.r#await(category_id).await
}

#[tauri::command]
#[specta::specta]
pub fn restart_library_updates(services: State<'_, ManagedServices>) {
    services.domain.server_subscriptions.restart_library_updates();
}

#[tauri::command]
#[specta::specta]
pub async fn get_library_statistics(services: State<'_, ManagedServices>) -> AppResult<LibraryStatistics> {
    services.domain.get_library_statistics.r#await().await
}
