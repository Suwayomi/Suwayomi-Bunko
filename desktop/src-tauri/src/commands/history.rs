use tauri::State;

use crate::domain::chapter::model::read_history_page::ReadHistoryPage;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn history_cleared_at(services: State<'_, ManagedServices>) -> AppResult<i64> {
    services.domain.read_history.cleared_at().await
}

#[tauri::command]
#[specta::specta]
pub async fn read_history_page(
    services: State<'_, ManagedServices>,
    cleared_at: i64,
    offset: i32,
    count: i32,
) -> AppResult<ReadHistoryPage> {
    services.domain.read_history.page(cleared_at, offset, count).await
}

#[tauri::command]
#[specta::specta]
pub async fn remove_from_history(
    services: State<'_, ManagedServices>,
    chapter_id: i64,
    manga_id: i64,
    last_read_at: Option<i64>,
) -> AppResult<()> {
    services.domain.read_history.remove(chapter_id, manga_id, last_read_at).await
}

#[tauri::command]
#[specta::specta]
pub async fn clear_history(services: State<'_, ManagedServices>, newest_read_at: i64) -> AppResult<()> {
    services.domain.read_history.clear(newest_read_at).await
}
