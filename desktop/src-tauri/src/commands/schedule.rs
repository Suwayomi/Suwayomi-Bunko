use tauri::State;

use crate::domain::schedule::get_release_schedule::ScheduledSeries;
use crate::domain::schedule::release_history::ReleaseHistory;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn get_release_schedule(services: State<'_, ManagedServices>, refresh: bool) -> AppResult<Vec<ScheduledSeries>> {
    services.domain.get_release_schedule.r#await(refresh).await
}

#[tauri::command]
#[specta::specta]
pub async fn get_recent_releases(services: State<'_, ManagedServices>) -> AppResult<Vec<ReleaseHistory>> {
    services.domain.get_recent_releases.r#await().await
}
