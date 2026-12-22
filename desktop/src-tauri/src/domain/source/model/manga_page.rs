use serde::Serialize;

use crate::domain::manga::model::manga::Manga;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct MangaPage {
    pub manga_list: Vec<Manga>,
    pub has_next_page: bool,
}
