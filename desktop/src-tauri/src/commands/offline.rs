use serde::{Deserialize, Serialize};
use tauri::State;

use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::offline::offline_chapter_store::{OfflineChapterMeta, OfflineChapterStore};
use crate::domain::offline::offline_manga::{group_by_manga, OfflineManga};
use crate::error::AppResult;
use crate::images::offline_cover_path;
use crate::ManagedServices;

#[derive(Debug, Clone, Copy, Deserialize, specta::Type)]
pub struct OfflineChapterKey {
    pub manga_id: i64,
    pub chapter_id: i64,
}

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct OfflineChapterEntry {
    pub meta: OfflineChapterMeta,
    pub cover: Option<String>,
}

fn cover_of(store: &OfflineChapterStore, manga_id: i64) -> Option<String> {
    store.cover_path(manga_id).map(|_| offline_cover_path(manga_id))
}

#[tauri::command]
#[specta::specta]
pub async fn save_offline(services: State<'_, ManagedServices>, manga_id: i64, chapters: Vec<Chapter>) -> AppResult<()> {
    if chapters.is_empty() {
        return Ok(());
    }
    let manga = services.domain.get_manga.r#await(manga_id).await?;
    services.domain.offline_chapters.download(manga, chapters);
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub fn remove_offline(services: State<'_, ManagedServices>, chapters: Vec<OfflineChapterKey>) {
    services.domain.offline_chapters.delete(chapters.into_iter().map(|c| (c.chapter_id, c.manga_id)).collect());
}

#[tauri::command]
#[specta::specta]
pub fn remove_all_offline(services: State<'_, ManagedServices>) {
    services.domain.offline_chapters.delete_all();
}

#[tauri::command]
#[specta::specta]
pub async fn offline_series(services: State<'_, ManagedServices>) -> AppResult<Vec<OfflineManga>> {
    let saved = services.domain.offline_chapters.downloaded_ids();
    services.domain.offline_chapters.read(move |store| {
        let metas = store.all().into_iter().filter(|m| saved.contains(&m.chapter.id)).collect();
        group_by_manga(metas, |id| cover_of(store, id))
    })
    .await
}

#[tauri::command]
#[specta::specta]
pub async fn offline_chapter_entries(
    services: State<'_, ManagedServices>,
    chapters: Vec<OfflineChapterKey>,
) -> AppResult<Vec<OfflineChapterEntry>> {
    services.domain.offline_chapters.read(move |store| {
        chapters
            .into_iter()
            .filter_map(|key| {
                let meta = store.read_meta(key.manga_id, key.chapter_id)?;
                Some(OfflineChapterEntry { meta, cover: cover_of(store, key.manga_id) })
            })
            .collect()
    })
    .await
}

#[tauri::command]
#[specta::specta]
pub async fn offline_manga_ids(services: State<'_, ManagedServices>) -> AppResult<Vec<i64>> {
    services.domain.offline_chapters.read(|store| {
        let mut ids: Vec<i64> = store.all().into_iter().map(|m| m.chapter.manga_id).collect();
        ids.sort_unstable();
        ids.dedup();
        ids
    })
    .await
}
