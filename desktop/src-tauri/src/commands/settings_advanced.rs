use serde::Serialize;
use tauri::State;

use crate::core::blocking::blocking;
use crate::error::AppResult;
use crate::images::{cache_size, clear_cache};
use crate::ManagedServices;

#[derive(Debug, Clone, Copy, Serialize, specta::Type)]
pub struct CacheSizes {
    pub image_cache: u64,
    pub chapter_cache: u64,
    pub offline: u64,
}

#[tauri::command]
#[specta::specta]
pub async fn cache_sizes(services: State<'_, ManagedServices>) -> AppResult<CacheSizes> {
    let images = services.state.paths.images_dir.clone();
    let chapters = services.state.paths.chapters_dir.clone();
    let store = std::sync::Arc::clone(&services.domain.offline_chapters.store);
    blocking(move || CacheSizes {
        image_cache: cache_size(&images),
        chapter_cache: cache_size(&chapters),
        offline: store.size_bytes(),
    })
    .await
}

#[tauri::command]
#[specta::specta]
pub async fn clear_image_cache(services: State<'_, ManagedServices>) -> AppResult<()> {
    let images = services.state.paths.images_dir.clone();
    blocking(move || clear_cache(&images)).await
}

#[tauri::command]
#[specta::specta]
pub async fn clear_chapter_cache(services: State<'_, ManagedServices>) -> AppResult<()> {
    let chapters = services.state.paths.chapters_dir.clone();
    blocking(move || clear_cache(&chapters)).await
}

#[tauri::command]
#[specta::specta]
pub async fn clear_server_cache(services: State<'_, ManagedServices>, pages: bool, thumbnails: bool) -> AppResult<()> {
    services.domain.clear_server_cache.r#await(pages, thumbnails).await
}
