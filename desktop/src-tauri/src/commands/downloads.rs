use tauri::State;

use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub fn restart_downloader(services: State<'_, ManagedServices>) {
    services.domain.server_subscriptions.restart_downloads();
}

#[tauri::command]
#[specta::specta]
pub async fn start_downloading(services: State<'_, ManagedServices>) -> AppResult<()> {
    services.domain.start_downloading.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn stop_downloading(services: State<'_, ManagedServices>) -> AppResult<()> {
    services.domain.stop_downloading.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn clear_download_queue(services: State<'_, ManagedServices>) -> AppResult<()> {
    services.domain.clear_download_queue.r#await().await
}

#[tauri::command]
#[specta::specta]
pub async fn stop_chapter_download(services: State<'_, ManagedServices>, chapter_id: i64) -> AppResult<()> {
    services.domain.stop_chapter_download.r#await(chapter_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn reorder_chapter_download(services: State<'_, ManagedServices>, chapter_id: i64, to: i32) -> AppResult<()> {
    services.domain.reorder_chapter_download.r#await(chapter_id, to).await
}

#[tauri::command]
#[specta::specta]
pub async fn batch_chapter_download(services: State<'_, ManagedServices>, chapter_ids: Vec<i64>) -> AppResult<()> {
    services.domain.batch_chapter_download.r#await(&chapter_ids).await
}

#[tauri::command]
#[specta::specta]
pub async fn delete_chapter_downloads(services: State<'_, ManagedServices>, chapter_ids: Vec<i64>, manga_ids: Vec<i64>) -> AppResult<()> {
    services.domain.delete_chapter_download.r#await(&chapter_ids, &manga_ids).await?;
    services.domain.chapter_lists.patch(&chapter_ids, |c| c.downloaded = false);
    Ok(())
}
