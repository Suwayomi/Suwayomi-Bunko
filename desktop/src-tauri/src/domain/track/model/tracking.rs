use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct TrackStatus {
    pub value: i32,
    pub name: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct Tracker {
    pub id: i32,
    pub name: String,
    pub icon: String,
    pub is_logged_in: bool,
    pub is_token_expired: bool,
    pub auth_url: Option<String>,
    pub scores: Vec<String>,
    pub statuses: Vec<TrackStatus>,
    pub supports_track_deletion: bool,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct TrackRecord {
    pub id: i32,
    pub tracker_id: i32,
    pub manga_id: i64,
    pub remote_id: i64,
    pub remote_url: String,
    pub title: String,
    pub status: i32,
    pub score: f64,
    pub display_score: String,
    pub last_chapter_read: f64,
    pub total_chapters: i32,
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type)]
pub struct TrackSearch {
    pub remote_id: i64,
    pub title: String,
    pub cover_url: String,
    pub summary: String,
    pub publishing_status: String,
    pub publishing_type: String,
    pub start_date: String,
    pub total_chapters: i32,
    pub tracking_url: String,
}

#[derive(Debug, Clone, Default, PartialEq, Deserialize, specta::Type)]
pub struct TrackUpdate {
    pub status: Option<i32>,
    pub score: Option<String>,
    pub last_chapter_read: Option<f64>,
}
