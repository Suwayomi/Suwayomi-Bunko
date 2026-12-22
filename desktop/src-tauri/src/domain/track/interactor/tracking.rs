use std::sync::Arc;

use crate::core::flow::logged;
use crate::domain::track::interactor::tracker_sessions::TrackerSessions;
use crate::domain::track::model::tracking::{TrackRecord, TrackSearch, TrackUpdate, Tracker};
use crate::domain::track::service::track_repository::TrackRepository;
use crate::error::{AppError, AppResult};

pub struct Tracking {
    repository: Arc<dyn TrackRepository>,
    sessions: Arc<TrackerSessions>,
}

impl Tracking {
    pub fn new(repository: Arc<dyn TrackRepository>, sessions: Arc<TrackerSessions>) -> Self {
        Self { repository, sessions }
    }

    pub async fn trackers(&self) -> AppResult<Vec<Tracker>> {
        let trackers = logged(self.repository.trackers(), || "Failed to load trackers".to_owned()).await?;
        for dead in trackers.iter().filter(|t| TrackerSessions::is_dead(t)) {
            self.drop_login(dead.id).await;
        }
        Ok(trackers.into_iter().map(|t| self.sessions.shown(t)).collect())
    }

    pub async fn records(&self, manga_id: i64) -> AppResult<Vec<TrackRecord>> {
        logged(self.repository.records(manga_id), || format!("Failed to load track records of {manga_id}")).await
    }

    pub async fn search(&self, tracker_id: i32, query: &str) -> AppResult<Vec<TrackSearch>> {
        let result = logged(self.repository.search(tracker_id, query.trim().to_owned()), || format!("Failed to search tracker {tracker_id}")).await;
        self.checked(tracker_id, result).await
    }

    pub async fn bind(&self, manga_id: i64, tracker_id: i32, remote_id: i64) -> AppResult<TrackRecord> {
        let result = logged(self.repository.bind(manga_id, tracker_id, remote_id), || format!("Failed to bind {manga_id} to tracker {tracker_id}")).await;
        self.checked(tracker_id, result).await
    }

    pub async fn update(&self, record_id: i32, tracker_id: i32, update: TrackUpdate) -> AppResult<Option<TrackRecord>> {
        let result = logged(self.repository.update(record_id, update), || format!("Failed to update track record {record_id}")).await;
        self.checked(tracker_id, result).await
    }

    pub async fn unbind(&self, record_id: i32, delete_remote: bool) -> AppResult<()> {
        logged(self.repository.unbind(record_id, delete_remote), || format!("Failed to unbind track record {record_id}")).await
    }

    pub async fn login_oauth(&self, tracker_id: i32, callback_url: String) -> AppResult<bool> {
        let logged_in = logged(self.repository.login_oauth(tracker_id, callback_url), || format!("Failed to log in to tracker {tracker_id}")).await?;
        if logged_in {
            self.sessions.renewed(tracker_id);
        }
        Ok(logged_in)
    }

    pub async fn login_credentials(&self, tracker_id: i32, username: &str, password: String) -> AppResult<bool> {
        let logged_in = logged(self.repository.login_credentials(tracker_id, username.to_owned(), password), || format!("Failed to log in to tracker {tracker_id}")).await?;
        if logged_in {
            self.sessions.renewed(tracker_id);
        }
        Ok(logged_in)
    }

    async fn checked<T>(&self, tracker_id: i32, result: AppResult<T>) -> AppResult<T> {
        match result {
            Err(err) if TrackerSessions::is_rejection(&err) => {
                self.drop_login(tracker_id).await;
                Err(AppError::TrackerSessionExpired { tracker_id, detail: err.to_string() })
            }
            other => other,
        }
    }

    async fn drop_login(&self, tracker_id: i32) {
        self.sessions.logged_out(tracker_id);
        let _ = logged(self.repository.logout(tracker_id), || format!("Failed to log out of tracker {tracker_id} after its login expired")).await;
    }

    pub async fn logout(&self, tracker_id: i32) -> AppResult<()> {
        logged(self.repository.logout(tracker_id), || format!("Failed to log out of tracker {tracker_id}")).await?;
        self.sessions.renewed(tracker_id);
        Ok(())
    }
}
