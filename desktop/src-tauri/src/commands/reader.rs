use serde::Serialize;
use tauri::State;

use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::model::chapter_list_filter::{next_readable, previous_readable};
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::chapter::service::chapter_lists::ListOwner;
use crate::core::image_kind::ImageKind;
use crate::domain::reader::page_image::{folder_name, page_file_name};
use crate::domain::reader::chapter_progress::ChapterProgress;
use crate::domain::reader::reader_progress_sync::SyncStatus;
use crate::domain::reader::service::reader_preferences::ReaderPreferences;
use crate::domain::reader::service::reader_mode_preferences::{ReaderModePreferences, ReaderModeSettings, ReaderModeValues};
use crate::error::{AppError, AppResult};
use crate::images::offline_page_path;
use crate::ManagedServices;

pub const OFFLINE_FALLBACK: std::time::Duration = std::time::Duration::from_millis(2_500);

#[tauri::command]
#[specta::specta]
pub async fn get_reader_chapters(
    services: State<'_, ManagedServices>,
    manga_id: i64,
    chapter_id: Option<i64>,
) -> AppResult<Vec<Chapter>> {
    let offline = match chapter_id {
        Some(chapter_id) => services.domain.offline_chapters.read(move |store| store.is_downloaded(manga_id, chapter_id)).await?,
        None => false,
    };
    let fetch = services.domain.get_chapters.r#await(manga_id);
    let chapters = if !offline {
        fetch.await?
    } else if let Ok(Ok(remote)) = tokio::time::timeout(OFFLINE_FALLBACK, fetch).await {
        remote
    } else {
        services.domain.offline_chapters.read(move |store| store.chapters_of(manga_id)).await?
    };
    let chapters = services.domain.reader_progress_sync.with_pending(chapters);
    services.domain.chapter_lists.keep(ListOwner::Reader, manga_id, &chapters);
    Ok(chapters)
}

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct ReaderPages {
    pub urls: Vec<String>,
    pub offline: bool,
}

#[tauri::command]
#[specta::specta]
pub async fn get_chapter_pages(services: State<'_, ManagedServices>, manga_id: i64, chapter_id: i64) -> AppResult<ReaderPages> {
    let saved = services
        .domain
        .offline_chapters
        .read(move |store| {
            store.read_meta(manga_id, chapter_id).map(|meta| (0..meta.page_count).map(|i| offline_page_path(manga_id, chapter_id, i)).collect())
        })
        .await?;
    match saved {
        Some(urls) => Ok(ReaderPages { urls, offline: true }),
        None => {
            let server_url = services.data.http.server_url();
            let ask = services.domain.get_chapter_pages.r#await(chapter_id);
            Ok(ReaderPages { urls: services.images.chapter_pages(server_url.as_ref(), chapter_id, ask).await?, offline: false })
        }
    }
}

#[tauri::command]
#[specta::specta]
pub fn progress_mark_read(services: State<'_, ManagedServices>, chapter_id: i64, manga_id: i64) {
    services.domain.reader_progress_sync.mark_read(chapter_id, manga_id);
}

#[tauri::command]
#[specta::specta]
pub fn progress_last_page_read(services: State<'_, ManagedServices>, chapter_id: i64, manga_id: i64, page: i32) {
    services.domain.reader_progress_sync.last_page_read(chapter_id, manga_id, page);
}

#[tauri::command]
#[specta::specta]
pub fn progress_page_offset(services: State<'_, ManagedServices>, chapter_id: i64, manga_id: i64, offset: i32) {
    services.domain.reader_progress_sync.page_offset(chapter_id, manga_id, offset);
}

#[tauri::command]
#[specta::specta]
pub fn set_reader_chapter(services: State<'_, ManagedServices>, chapter_id: i64) {
    services.domain.auto_delete_downloads.set_reader_chapter(chapter_id);
}

#[tauri::command]
#[specta::specta]
pub fn reader_closed(services: State<'_, ManagedServices>) {
    services.domain.auto_delete_downloads.reader_closed();
}

#[tauri::command]
#[specta::specta]
pub fn sync_status(services: State<'_, ManagedServices>) -> SyncStatus {
    services.domain.reader_progress_sync.status()
}

#[tauri::command]
#[specta::specta]
pub fn queued_progress(services: State<'_, ManagedServices>) -> Vec<ChapterProgress> {
    services.domain.reader_progress_sync.queued()
}

#[tauri::command]
#[specta::specta]
pub fn reader_mode_settings(mode: String, values: Option<ReaderModeValues>) -> ReaderModeSettings {
    ReaderModePreferences::new(&mode, values.as_ref()).settings()
}

#[tauri::command]
#[specta::specta]
pub async fn set_manga_reader_mode(services: State<'_, ManagedServices>, manga_id: i64, mode: String) -> AppResult<()> {
    let manga = services.domain.get_manga.r#await(manga_id).await?;
    services.domain.update_manga_meta.r#await(&manga, mode).await
}

#[tauri::command]
#[specta::specta]
pub async fn queue_chapter_download(services: State<'_, ManagedServices>, chapter_id: i64) -> AppResult<()> {
    services.domain.queue_chapter_download.r#await(chapter_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn save_page(
    services: State<'_, ManagedServices>,
    page_url: String,
    manga_title: String,
    chapter_name: String,
    page: i32,
) -> AppResult<String> {
    let (path, query) = page_url.split_once('?').map_or((page_url.as_str(), None), |(p, q)| (p, Some(q)));
    let bytes = crate::images::read_image(&services, path, query).await?;
    let extension = ImageKind::ext_of(&bytes);
    let name = page_file_name(&manga_title, &chapter_name, page + 1, extension);
    let tree = ReaderPreferences::new(&*services.state.settings.read().await).image_save_folder().to_owned();
    let saved = services.page_image_store.save(&tree, &folder_name(&manga_title), &name, Vec::from(bytes)).await.inspect_err(|err| {
        tracing::warn!("Failed to save page {page} of {chapter_name}: {err}");
    })?;
    saved.into_os_string().into_string().map_err(|_| AppError::Platform("The saved path is not valid text".to_owned()))
}

#[tauri::command]
#[specta::specta]
pub fn cancel_image(services: State<'_, ManagedServices>, url: String) {
    crate::images::cancel_image(&services, &url);
}

#[tauri::command]
#[specta::specta]
pub async fn image_save_folder(services: State<'_, ManagedServices>) -> AppResult<String> {
    let tree = ReaderPreferences::new(&*services.state.settings.read().await).image_save_folder().to_owned();
    let root = services.page_image_store.root(&tree)?;
    root.into_os_string().into_string().map_err(|_| AppError::Platform("The folder path is not valid text".to_owned()))
}

#[tauri::command]
#[specta::specta]
pub async fn set_keep_screen_on(window: tauri::WebviewWindow, on: bool) -> AppResult<()> {
    crate::platform::keep_screen_on::set(&window, on).await
}

#[derive(Debug, serde::Serialize, specta::Type)]
pub struct ReaderNeighbours {
    pub previous: Option<i64>,
    pub next: Option<i64>,
}

#[tauri::command]
#[specta::specta]
pub async fn reader_neighbours(
    services: State<'_, ManagedServices>,
    manga_id: i64,
    chapter_id: i64,
    options: Option<ChapterListOptions>,
) -> AppResult<ReaderNeighbours> {
    let chapters = match services.domain.chapter_lists.get(ListOwner::Reader, manga_id) {
        Some(chapters) => chapters,
        None => get_reader_chapters(services, manga_id, Some(chapter_id)).await?.into(),
    };
    let Some(current) = chapters.iter().find(|c| c.id == chapter_id) else {
        return Ok(ReaderNeighbours { previous: None, next: None });
    };
    Ok(ReaderNeighbours {
        previous: previous_readable(&chapters, current, options.as_ref()).map(|c| c.id),
        next: next_readable(&chapters, current, options.as_ref()).map(|c| c.id),
    })
}
