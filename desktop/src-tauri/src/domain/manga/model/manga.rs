use std::sync::Arc;

use serde::Serialize;

use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::source::model::source::Source;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct Manga {
    pub id: i64,
    pub source_id: String,
    pub url: String,
    pub title: String,
    pub thumbnail_url: Option<String>,
    pub thumbnail_url_last_fetched: i64,
    pub initialized: bool,
    pub artist: Option<String>,
    pub author: Option<String>,
    pub description: Option<String>,
    pub genre: Vec<String>,
    pub status: MangaStatus,
    pub in_library: bool,
    pub source: Option<Arc<Source>>,
    pub update_strategy: UpdateStrategy,
    pub meta: MangaMeta,
    pub real_url: Option<String>,
    pub last_fetched_at: Option<i64>,
    pub chapters_last_fetched_at: Option<i64>,
    pub in_library_at: i64,
    pub unread_count: Option<i32>,
    pub download_count: Option<i32>,
    pub chapter_count: Option<i32>,
    pub last_chapter_read_time: Option<i64>,
    pub age: Option<i64>,
    pub chapters_age: Option<i64>,
    pub bookmark_count: Option<i32>,
    pub latest_upload_at: Option<i64>,
    pub latest_fetch_at: Option<i64>,
    pub last_read_at: Option<i64>,
}

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct MangaMeta {
    pub bunko_reader_mode: String,
    pub chapter_options: Option<ChapterListOptions>,
    pub orientation: Option<String>,
}

impl MangaMeta {
    pub const DEFAULT_READER_MODE: &str = "default";
}

impl Default for MangaMeta {
    fn default() -> Self {
        Self { bunko_reader_mode: Self::DEFAULT_READER_MODE.to_owned(), chapter_options: None, orientation: None }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum MangaStatus {
    Unknown,
    Ongoing,
    Completed,
    Licensed,
    PublishingFinished,
    Cancelled,
    OnHiatus,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum UpdateStrategy {
    AlwaysUpdate,
    OnlyFetchOnce,
}
