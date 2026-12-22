use crate::core::flow::{Flow, StreamFlow};
use crate::domain::library::model::library_statistics::LibraryStatistics;
use crate::domain::library::model::updater_jobs_info::UpdaterJobsInfo;
use crate::domain::manga::model::manga::Manga;
use crate::domain::schedule::release_history::ReleaseHistory;

pub trait LibraryRepository: Send + Sync {
    fn add_manga_to_library(&self, manga_id: i64) -> Flow<'_, ()>;

    fn remove_manga_from_library(&self, manga_ids: Vec<i64>) -> Flow<'_, ()>;

    fn get_library_manga(&self) -> Flow<'_, Vec<Manga>>;

    fn get_library_manga_from_source(&self, source_id: &str) -> Flow<'_, Vec<Manga>>;

    fn get_library_manga_with_title(&self, title: String) -> Flow<'_, Vec<Manga>>;

    fn get_release_history(&self, since: i64) -> Flow<'_, Vec<ReleaseHistory>>;

    fn get_statistics(&self) -> Flow<'_, LibraryStatistics>;

    fn library_update_subscription(&self) -> StreamFlow<'_, UpdaterJobsInfo>;
}
