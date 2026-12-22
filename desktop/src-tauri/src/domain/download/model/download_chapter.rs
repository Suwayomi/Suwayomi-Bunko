use serde::{Deserialize, Serialize};

use super::download_state::DownloadState;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct DownloadQueueItem {
    pub position: i32,
    pub progress: f32,
    pub state: DownloadState,
    pub tries: i32,
    pub chapter: DownloadChapter,
    pub manga: DownloadManga,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
pub struct DownloadChapter {
    pub id: i64,
    pub name: String,
    pub page_count: i32,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
pub struct DownloadManga {
    pub id: i64,
    pub title: String,
    pub thumbnail_url: Option<String>,
    pub thumbnail_url_last_fetched: i64,
}
