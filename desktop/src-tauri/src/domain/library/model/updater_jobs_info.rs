use serde::Serialize;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, specta::Type)]
pub struct UpdaterJobsInfo {
    pub finished_jobs: i32,
    pub is_running: bool,
    pub skipped_categories_count: i32,
    pub skipped_mangas_count: i32,
    pub total_jobs: i32,
}
