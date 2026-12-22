use serde::Serialize;

use crate::domain::updates::model::manga_and_chapter::MangaAndChapter;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct ReadHistoryPage {
    pub entries: Vec<MangaAndChapter>,
    pub has_next_page: bool,
}
