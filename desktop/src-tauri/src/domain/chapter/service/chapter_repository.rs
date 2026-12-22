use serde::Deserialize;

use crate::core::flow::Flow;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::model::read_history_page::ReadHistoryPage;
use crate::domain::updates::model::manga_and_chapter::MangaAndChapter;
use crate::domain::base::meta_key::MetaKey;

#[derive(Debug, Clone, Copy, Default, Deserialize, specta::Type)]
pub struct ChapterPatch {
    pub bookmarked: Option<bool>,
    pub read: Option<bool>,
    pub last_page_read: Option<i32>,
}

pub trait ChapterRepository: Send + Sync {
    fn get_chapters(&self, manga_id: i64) -> Flow<'_, Vec<Chapter>>;

    fn get_chapters_of(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<Chapter>>;

    fn get_last_read(&self) -> Flow<'_, Option<MangaAndChapter>>;

    fn get_read_history(&self, since: i64, first: i32, offset: i32) -> Flow<'_, ReadHistoryPage>;

    fn update_chapter(&self, chapter_id: i64, patch: ChapterPatch) -> Flow<'_, Vec<i64>>;

    fn update_chapters(&self, chapter_ids: Vec<i64>, patch: ChapterPatch) -> Flow<'_, Vec<i64>>;

    fn update_chapter_meta(&self, chapter_id: i64, key: MetaKey, value: String) -> Flow<'_, ()>;

    fn fetch_chapters(&self, manga_id: i64) -> Flow<'_, Vec<Chapter>>;

    fn get_pages(&self, chapter_id: i64) -> Flow<'_, Vec<String>>;

    fn delete_downloaded_chapter(&self, chapter_id: i64) -> Flow<'_, ()>;

    fn delete_downloaded_chapters(&self, chapter_ids: Vec<i64>) -> Flow<'_, ()>;
}
