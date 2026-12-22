use tauri::State;

use crate::domain::manga::interactor::find_migration_match::MigrationMatch;
use crate::domain::manga::interactor::migrate_manga::MigrationOptions;
use crate::domain::manga::model::manga::Manga;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_library_manga(services: State<'_, ManagedServices>) -> AppResult<Vec<Manga>> {
    services.domain.get_library_manga.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn get_library_manga_from_source(services: State<'_, ManagedServices>, source_id: String) -> AppResult<Vec<Manga>> {
    services.domain.get_library_manga_from_source.r#await(&source_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_duplicate_library_manga(services: State<'_, ManagedServices>, manga_id: i64, title: String) -> AppResult<Vec<Manga>> {
    services.domain.get_duplicate_library_manga.r#await(manga_id, &title).await
}

#[tauri::command]
#[specta::specta]
pub async fn find_migration_match(
    services: State<'_, ManagedServices>,
    title: String,
    source_id: String,
    source_ids: Vec<String>,
    keywords: String,
    by_chapter_number: bool,
) -> AppResult<Option<MigrationMatch>> {
    services.domain.find_migration_match.r#await(&title, &source_id, source_ids, &keywords, by_chapter_number).await
}

#[tauri::command]
#[specta::specta]
pub async fn migrate_manga(
    services: State<'_, ManagedServices>,
    from_id: i64,
    to_id: i64,
    options: MigrationOptions,
    replace: bool,
) -> AppResult<()> {
    services.domain.migrate_manga.r#await(from_id, to_id, options, replace).await
}
