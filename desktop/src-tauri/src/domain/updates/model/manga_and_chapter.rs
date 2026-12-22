use serde::Serialize;

use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::manga::model::manga::Manga;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct MangaAndChapter {
    pub manga: Manga,
    pub chapter: Chapter,
}
