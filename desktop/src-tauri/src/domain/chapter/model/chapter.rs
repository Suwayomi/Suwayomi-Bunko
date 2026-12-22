use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, specta::Type)]
pub struct Chapter {
    pub id: i64,
    pub url: String,
    pub name: String,
    pub upload_date: i64,
    pub chapter_number: f32,
    pub scanlator: Option<String>,
    pub manga_id: i64,
    pub read: bool,
    pub bookmarked: bool,
    pub last_page_read: i32,
    pub index: i32,
    pub fetched_at: i64,
    pub real_url: Option<String>,
    pub page_count: Option<i32>,
    pub last_read_at: Option<i64>,
    pub downloaded: bool,
    pub meta: ChapterMeta,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, specta::Type)]
pub struct ChapterMeta {
    pub bunko_page_offset: i32,
    pub history_hidden_at: i64,
}
