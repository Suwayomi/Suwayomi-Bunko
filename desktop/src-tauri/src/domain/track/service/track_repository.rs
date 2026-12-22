use crate::core::flow::Flow;
use crate::domain::track::model::tracking::{TrackRecord, TrackSearch, TrackUpdate, Tracker};

pub trait TrackRepository: Send + Sync {
    fn trackers(&self) -> Flow<'_, Vec<Tracker>>;

    fn records(&self, manga_id: i64) -> Flow<'_, Vec<TrackRecord>>;

    fn search(&self, tracker_id: i32, query: String) -> Flow<'_, Vec<TrackSearch>>;

    fn bind(&self, manga_id: i64, tracker_id: i32, remote_id: i64) -> Flow<'_, TrackRecord>;

    fn update(&self, record_id: i32, update: TrackUpdate) -> Flow<'_, Option<TrackRecord>>;

    fn sync_progress(&self, manga_id: i64) -> Flow<'_, ()>;

    fn unbind(&self, record_id: i32, delete_remote: bool) -> Flow<'_, ()>;

    fn login_oauth(&self, tracker_id: i32, callback_url: String) -> Flow<'_, bool>;

    fn login_credentials(&self, tracker_id: i32, username: String, password: String) -> Flow<'_, bool>;

    fn logout(&self, tracker_id: i32) -> Flow<'_, ()>;
}
