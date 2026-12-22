use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::Arc;

use futures_util::future::try_join_all;
use serde::Deserialize;

use crate::core::flow::logged;
use crate::domain::category::model::category::Category;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::service::chapter_repository::{ChapterPatch, ChapterRepository};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::model::manga::Manga;
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::domain::track::model::tracking::TrackRecord;
use crate::domain::track::service::track_repository::TrackRepository;
use crate::error::{AppError, AppResult};
use crate::domain::base::meta_key::MetaKey;

#[derive(Debug, Clone, Copy, Deserialize, specta::Type)]
pub struct MigrationOptions {
    pub chapters: bool,
    pub categories: bool,
    pub tracking: bool,
    pub entry_settings: bool,
    pub delete_downloads: bool,
}

impl Default for MigrationOptions {
    fn default() -> Self {
        Self { chapters: true, categories: true, tracking: true, entry_settings: true, delete_downloads: false }
    }
}

pub struct MigrateManga {
    manga_repository: Arc<dyn MangaRepository>,
    chapter_repository: Arc<dyn ChapterRepository>,
    category_repository: Arc<dyn CategoryRepository>,
    library_repository: Arc<dyn LibraryRepository>,
    track_repository: Arc<dyn TrackRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl MigrateManga {
    pub fn new(
        manga_repository: Arc<dyn MangaRepository>,
        chapter_repository: Arc<dyn ChapterRepository>,
        category_repository: Arc<dyn CategoryRepository>,
        library_repository: Arc<dyn LibraryRepository>,
        track_repository: Arc<dyn TrackRepository>,
        server_listeners: Arc<ServerListeners>,
    ) -> Self {
        Self { manga_repository, chapter_repository, category_repository, library_repository, track_repository, server_listeners }
    }

    pub async fn r#await(
        &self,
        from_id: i64,
        to_id: i64,
        options: MigrationOptions,
        replace: bool) -> AppResult<()> {
        let result = logged(self.migrate(from_id, to_id, options, replace), || {
            format!("Failed to migrate {from_id} to {to_id}")
        })
        .await;
        self.server_listeners.update_library();
        result
    }

    async fn migrate(&self, from_id: i64, to_id: i64, options: MigrationOptions, replace: bool) -> AppResult<()> {
        if from_id == to_id {
            return Err(AppError::Validation("can't migrate an entry onto itself".to_owned()));
        }
        let from = self.manga_repository.get_manga(from_id).await?;
        let to = self.manga_repository.get_manga(to_id).await?;
        if !to.initialized {
            if let Err(err) = self.manga_repository.refresh_manga(to.id).await {
                tracing::warn!("Couldn't refresh {} before migrating onto it: {err}", to.id);
            }
        }
        let old_chapters =
            if options.chapters || options.delete_downloads { self.chapter_repository.get_chapters(from.id).await? } else { Vec::new() };
        let old_categories: Vec<Category> = if options.categories {
            self.category_repository.get_manga_categories(from.id).await?.into_iter().filter(|c| c.id != Category::DEFAULT_ID).collect()
        } else {
            Vec::new()
        };
        let old_records: Vec<TrackRecord> =
            if options.tracking || replace { self.track_repository.records(from.id).await? } else { Vec::new() };

        if options.chapters {
            let new_chapters = self.chapter_repository.fetch_chapters(to.id).await?;
            self.copy_chapters(&old_chapters, &new_chapters).await?;
        }

        if !to.in_library {
            self.library_repository.add_manga_to_library(to.id).await?;
        }
        if !old_categories.is_empty() {
            let ids: Vec<i64> = old_categories.iter().map(|c| c.id).collect();
            self.category_repository.update_mangas_categories(vec![to.id], ids, Vec::new()).await?;
        }

        if options.tracking && !old_records.is_empty() {
            let bound: HashSet<(i32, i64)> =
                self.track_repository.records(to.id).await?.into_iter().map(|r| (r.tracker_id, r.remote_id)).collect();
            let binds = old_records
                .iter()
                .filter(|r| !bound.contains(&(r.tracker_id, r.remote_id)))
                .map(|record| self.track_repository.bind(to.id, record.tracker_id, record.remote_id));
            try_join_all(binds).await?;
        }

        if options.entry_settings {
            self.copy_entry_settings(&from, to.id).await?;
        }

        if !replace {
            return Ok(());
        }
        for record in &old_records {
            if let Err(err) = self.track_repository.unbind(record.id, false).await {
                tracing::warn!("Couldn't unbind tracker {} from {}: {err}", record.tracker_id, from.id);
            }
        }
        if options.delete_downloads {
            let downloaded: Vec<i64> = old_chapters.iter().filter(|c| c.downloaded).map(|c| c.id).collect();
            if !downloaded.is_empty() {
                self.chapter_repository.delete_downloaded_chapters(downloaded).await?;
            }
        }
        if from.in_library {
            self.library_repository.remove_manga_from_library(vec![from.id]).await?;
        }
        Ok(())
    }

    async fn copy_entry_settings(&self, from: &Manga, manga_id: i64) -> AppResult<()> {
        let meta = &from.meta;
        let entries = [
            Some(meta.bunko_reader_mode.clone()).filter(|mode| !mode.is_empty()).map(|mode| (MetaKey::ReaderMode, mode)),
            meta.chapter_options.as_ref().and_then(|options| {
                serde_json::to_string(&options.as_default()).ok().map(|json| (MetaKey::ChapterOptions, json))
            }),
            meta.orientation.clone().map(|orientation| (MetaKey::Orientation, orientation)),
        ];
        for (key, value) in entries.into_iter().flatten() {
            self.manga_repository.update_manga_meta(manga_id, key, value).await?;
        }
        Ok(())
    }

    async fn copy_chapters(&self, old: &[Chapter], new: &[Chapter]) -> AppResult<()> {
        let changes = ChapterChanges::of(old, new);
        if !changes.read.is_empty() {
            self.chapter_repository.update_chapters(changes.read, ChapterPatch { read: Some(true), ..ChapterPatch::default() }).await?;
        }
        if !changes.bookmarked.is_empty() {
            let patch = ChapterPatch { bookmarked: Some(true), ..ChapterPatch::default() };
            self.chapter_repository.update_chapters(changes.bookmarked, patch).await?;
        }
        let mut by_page: BTreeMap<i32, Vec<i64>> = BTreeMap::new();
        for (chapter_id, page) in changes.started {
            by_page.entry(page).or_default().push(chapter_id);
        }
        for (page, ids) in by_page {
            let patch = ChapterPatch { last_page_read: Some(page), ..ChapterPatch::default() };
            self.chapter_repository.update_chapters(ids, patch).await?;
        }
        Ok(())
    }
}

#[derive(Debug, Default, PartialEq)]
struct ChapterChanges {
    read: Vec<i64>,
    bookmarked: Vec<i64>,
    started: Vec<(i64, i32)>,
}

impl ChapterChanges {
    fn of(old: &[Chapter], new: &[Chapter]) -> Self {
        let numbered = |c: &&Chapter| c.chapter_number >= 0.0;
        let highest_read = old.iter().filter(|c| c.read).filter(numbered).map(|c| c.chapter_number).reduce(f32::max);
        let read: Vec<i64> = match highest_read {
            None => Vec::new(),
            Some(highest) => new.iter().filter(numbered).filter(|c| !c.read && c.chapter_number <= highest).map(|c| c.id).collect(),
        };
        let mut by_number: HashMap<u32, Vec<&Chapter>> = HashMap::new();
        for chapter in new.iter().filter(numbered) {
            by_number.entry(chapter.chapter_number.to_bits()).or_default().push(chapter);
        }
        let mut bookmarked: Vec<i64> = Vec::new();
        let mut seen: HashSet<i64> = HashSet::new();
        for chapter in old.iter().filter(|c| c.bookmarked).filter(numbered) {
            for target in by_number.get(&chapter.chapter_number.to_bits()).into_iter().flatten() {
                if !target.bookmarked && seen.insert(target.id) {
                    bookmarked.push(target.id);
                }
            }
        }
        let marked: HashSet<i64> = read.iter().copied().collect();
        let started = old
            .iter()
            .filter(|c| !c.read && c.last_page_read > 0)
            .filter(numbered)
            .filter_map(|chapter| {
                let target = by_number.get(&chapter.chapter_number.to_bits())?.first()?;
                (!target.read && !marked.contains(&target.id)).then_some((target.id, chapter.last_page_read))
            })
            .collect();
        Self { read, bookmarked, started }
    }
}

#[cfg(test)]
mod tests {
    use super::ChapterChanges;
    use crate::domain::chapter::model::chapter::{Chapter, ChapterMeta};

    fn chapter(id: i64, number: f32, read: bool, bookmarked: bool, last_page_read: i32) -> Chapter {
        Chapter {
            id,
            url: String::new(),
            name: format!("Chapter {number}"),
            upload_date: 0,
            chapter_number: number,
            scanlator: None,
            manga_id: 1,
            read,
            bookmarked,
            last_page_read,
            index: id as i32,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: false,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn carries_read_bookmarks_and_progress_by_chapter_number() {
        let old = vec![
            chapter(1, 1.0, true, false, 0),
            chapter(2, 2.0, true, true, 0),
            chapter(3, 3.0, false, false, 7),
            chapter(4, 4.0, false, true, 0),
            chapter(5, -1.0, true, true, 3),
        ];
        let new = vec![
            chapter(11, 1.0, false, false, 0),
            chapter(12, 2.0, false, false, 0),
            chapter(13, 2.5, false, false, 0),
            chapter(14, 3.0, false, false, 0),
            chapter(15, 4.0, false, true, 0),
            chapter(16, 4.0, false, false, 0),
            chapter(17, -1.0, false, false, 0),
        ];
        let changes = ChapterChanges::of(&old, &new);
        assert_eq!(changes.read, vec![11, 12]);
        assert_eq!(changes.bookmarked, vec![12, 16]);
        assert_eq!(changes.started, vec![(14, 7)]);
    }

    #[test]
    fn nothing_read_means_nothing_marked() {
        let old = vec![chapter(1, 1.0, false, false, 0)];
        let new = vec![chapter(11, 1.0, false, false, 0)];
        assert_eq!(ChapterChanges::of(&old, &new), ChapterChanges::default());
    }
}
