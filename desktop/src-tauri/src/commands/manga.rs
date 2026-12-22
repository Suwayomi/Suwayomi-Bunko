use std::sync::Arc;

use serde::Serialize;
use tauri::State;

use crate::core::blocking::blocking_result;
use crate::core::theme::{Scheme, ThemePreset};
use crate::domain::category::model::category::{Category, MangaCategories};
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::model::chapter_list_filter::{apply_chapter_options, missing_chapter_count, scanlators, without_excluded_scanlators};
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::chapter::service::chapter_lists::ListOwner;
use crate::domain::chapter::service::chapter_repository::ChapterPatch;
use crate::domain::manga::accent::cover_accents::{CoverAccentScheme, MangaCover};
use crate::domain::manga::model::manga::Manga;
use crate::error::AppResult;
use crate::ManagedServices;

#[derive(Debug, Serialize, specta::Type)]
pub struct ChapterListView {
    pub visible: Vec<i64>,
    pub scanlators: Vec<String>,
    pub missing_chapter_count: i32,
}

impl ChapterListView {
    fn of(chapters: &[Chapter], options: &ChapterListOptions, is_saved_on_device: impl Fn(&Chapter) -> bool) -> Self {
        Self {
            visible: apply_chapter_options(chapters, options, is_saved_on_device).iter().map(|c| c.id).collect(),
            scanlators: scanlators(chapters),
            missing_chapter_count: missing_chapter_count(without_excluded_scanlators(chapters, options)),
        }
    }
}

#[tauri::command]
#[specta::specta]
pub async fn get_manga(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Manga> {
    services.domain.get_manga.r#await(manga_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_cover_accent(
    services: State<'_, ManagedServices>,
    manga_id: i64,
    theme: ThemePreset,
    dark: bool,
    pure_black: bool,
) -> AppResult<Option<CoverAccentScheme>> {
    let accents = Arc::clone(&services.domain.cover_accents);
    let base = theme.base_on(if dark { Scheme::Dark } else { Scheme::Light }, pure_black);
    blocking_result(move || accents.scheme(manga_id, base)).await
}

#[tauri::command]
#[specta::specta]
pub async fn record_cover_accent(services: State<'_, ManagedServices>, manga: MangaCover) -> AppResult<()> {
    services.domain.cover_accents.record(manga).await
}

#[tauri::command]
#[specta::specta]
pub fn precache_cover_accents(services: State<'_, ManagedServices>, manga: Vec<MangaCover>) {
    services.domain.cover_accents.precache(manga);
}

#[tauri::command]
#[specta::specta]
pub async fn refresh_manga(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Manga> {
    services.domain.refresh_manga.r#await(manga_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_chapters(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Vec<Chapter>> {
    let chapters = services.domain.get_chapters.r#await(manga_id).await?;
    services.domain.chapter_lists.keep(ListOwner::MangaScreen, manga_id, &chapters);
    Ok(chapters)
}

#[tauri::command]
#[specta::specta]
pub async fn refresh_chapters(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Vec<Chapter>> {
    let chapters = services.domain.refresh_chapters.r#await(manga_id).await?;
    if !chapters.is_empty() {
        services.domain.chapter_lists.keep(ListOwner::MangaScreen, manga_id, &chapters);
    }
    Ok(chapters)
}

#[tauri::command]
#[specta::specta]
pub async fn update_chapters(
    services: State<'_, ManagedServices>,
    chapter_ids: Vec<i64>,
    manga_ids: Vec<i64>,
    patch: ChapterPatch,
) -> AppResult<()> {
    services.domain.update_chapter.r#await(&chapter_ids, &manga_ids, patch).await?;
    services.domain.chapter_lists.patch(&chapter_ids, |c| {
        c.read = patch.read.unwrap_or(c.read);
        c.bookmarked = patch.bookmarked.unwrap_or(c.bookmarked);
        c.last_page_read = patch.last_page_read.unwrap_or(c.last_page_read);
    });
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub async fn set_chapter_list_options(
    services: State<'_, ManagedServices>,
    manga_id: i64,
    options: Option<ChapterListOptions>,
) -> AppResult<()> {
    services.domain.set_chapter_list_options.r#await(manga_id, options.as_ref()).await
}

#[tauri::command]
#[specta::specta]
pub async fn chapter_list_view(
    services: State<'_, ManagedServices>,
    manga_id: i64,
    options: ChapterListOptions,
) -> AppResult<ChapterListView> {
    let chapters = match services.domain.chapter_lists.get(ListOwner::MangaScreen, manga_id) {
        Some(chapters) => chapters,
        None => {
            let chapters = services.domain.get_chapters.r#await(manga_id).await?;
            services.domain.chapter_lists.keep(ListOwner::MangaScreen, manga_id, &chapters);
            chapters.into()
        }
    };
    let saved = services.domain.offline_chapters.downloaded_ids();
    Ok(ChapterListView::of(&chapters, &options, |c| saved.contains(&c.id)))
}

#[tauri::command]
#[specta::specta]
pub async fn add_manga_to_library(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<()> {
    services.domain.add_manga_to_library.r#await(manga_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn remove_manga_from_library(services: State<'_, ManagedServices>, manga_ids: Vec<i64>) -> AppResult<()> {
    services.domain.remove_manga_from_library.r#await(&manga_ids).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_manga_categories(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Vec<Category>> {
    services.domain.get_manga_categories.r#await(manga_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_mangas_categories(services: State<'_, ManagedServices>, manga_ids: Vec<i64>) -> AppResult<Vec<MangaCategories>> {
    services.domain.get_mangas_categories.r#await(&manga_ids).await
}

#[tauri::command]
#[specta::specta]
pub async fn set_manga_categories(
    services: State<'_, ManagedServices>,
    manga_ids: Vec<i64>,
    add: Vec<i64>,
    remove: Vec<i64>,
) -> AppResult<()> {
    services.domain.update_mangas_categories.r#await(&manga_ids, &add, &remove).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_mangas(services: State<'_, ManagedServices>, manga_ids: Vec<i64>) -> AppResult<Vec<Manga>> {
    services.domain.get_mangas.r#await(&manga_ids).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_mangas_chapters(services: State<'_, ManagedServices>, manga_ids: Vec<i64>) -> AppResult<Vec<Chapter>> {
    services.domain.get_mangas_chapters.r#await(&manga_ids).await
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::chapter::model::chapter::ChapterMeta;
    use crate::domain::library::model::filter_state::FilterState;

    fn chapter(number: i32, scanlator: &str) -> Chapter {
        Chapter {
            id: i64::from(number),
            url: String::new(),
            name: format!("Chapter {number}"),
            upload_date: 0,
            chapter_number: number as f32,
            scanlator: Some(scanlator.to_owned()),
            manga_id: 1,
            read: number == 2,
            bookmarked: false,
            last_page_read: 0,
            index: number,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: false,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn only_a_hidden_scanlator_opens_gaps_and_it_stays_in_the_list() {
        let chapters = [chapter(1, "A"), chapter(2, "A"), chapter(3, "B"), chapter(4, "B"), chapter(5, "A")];
        let view = |options: ChapterListOptions| ChapterListView::of(&chapters, &options, |_| false);

        let unread = ChapterListOptions { unread: FilterState::Included, ..ChapterListOptions::default() };
        let shown = view(unread.clone());
        assert_eq!((shown.visible, shown.missing_chapter_count), (vec![5, 4, 3, 1], 0));

        let without_b = view(ChapterListOptions { excluded_scanlators: ["B".to_owned()].into(), ..unread });
        assert_eq!((without_b.visible, without_b.missing_chapter_count), (vec![5, 1], 2));
        assert_eq!(without_b.scanlators, ["A", "B"]);
    }
}
