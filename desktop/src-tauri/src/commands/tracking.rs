use tauri::State;

use crate::domain::track::model::tracking::{TrackRecord, TrackSearch, TrackUpdate, Tracker};
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_trackers(services: State<'_, ManagedServices>) -> AppResult<Vec<Tracker>> {
    services.domain.tracking.trackers().await
}

#[tauri::command]
#[specta::specta]
pub async fn get_track_records(services: State<'_, ManagedServices>, manga_id: i64) -> AppResult<Vec<TrackRecord>> {
    services.domain.tracking.records(manga_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn search_tracker(services: State<'_, ManagedServices>, tracker_id: i32, query: String) -> AppResult<Vec<TrackSearch>> {
    services.domain.tracking.search(tracker_id, &query).await
}

#[tauri::command]
#[specta::specta]
pub async fn bind_track(services: State<'_, ManagedServices>, manga_id: i64, tracker_id: i32, remote_id: i64) -> AppResult<TrackRecord> {
    services.domain.tracking.bind(manga_id, tracker_id, remote_id).await
}

#[tauri::command]
#[specta::specta]
pub async fn update_track(services: State<'_, ManagedServices>, record_id: i32, tracker_id: i32, update: TrackUpdate) -> AppResult<Option<TrackRecord>> {
    services.domain.tracking.update(record_id, tracker_id, update).await
}

#[tauri::command]
#[specta::specta]
pub async fn unbind_track(services: State<'_, ManagedServices>, record_id: i32, delete_remote: bool) -> AppResult<()> {
    services.domain.tracking.unbind(record_id, delete_remote).await
}

#[tauri::command]
#[specta::specta]
pub async fn begin_tracker_oauth(services: State<'_, ManagedServices>, tracker: Tracker) -> AppResult<Option<String>> {
    services.domain.tracker_oauth.begin(&tracker).await
}

#[tauri::command]
#[specta::specta]
pub async fn login_tracker_credentials(services: State<'_, ManagedServices>, tracker_id: i32, username: String, password: String) -> AppResult<bool> {
    services.domain.tracking.login_credentials(tracker_id, username.trim(), password).await
}

#[tauri::command]
#[specta::specta]
pub async fn logout_tracker(services: State<'_, ManagedServices>, tracker_id: i32) -> AppResult<()> {
    services.domain.tracking.logout(tracker_id).await
}
