use serde::Serialize;

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type)]
pub struct LibraryStatistics {
    pub in_library: i32,
    pub completed: i32,
    pub in_global_update: i32,
    pub started: i32,
    pub local: i32,
    pub total_chapters: i32,
    pub read_chapters: i32,
    pub downloaded_chapters: i32,
    pub tracked_entries: i32,
    pub mean_score: Option<f64>,
    pub trackers_used: i32,
}
