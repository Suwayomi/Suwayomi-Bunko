use std::collections::BTreeMap;
use std::sync::Arc;

use serde::Serialize;
use tokio::sync::Mutex;

use crate::core::blocking::{blocking, blocking_result};
use crate::core::flow::{logged, Flow};
use crate::core::time::{millis, now_millis, times, HOUR, YEAR};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::model::manga::Manga;
use crate::domain::schedule::ani_list_status_store::{AniListStatusStore, StoredStatus};
use crate::domain::schedule::ani_list_statuses::AniListStatuses;
use crate::domain::schedule::release_estimate::{estimate_release, AniListStatus, ReleaseEstimate};
use crate::domain::schedule::release_history::ReleaseHistory;
use crate::domain::server::http_client::ExternalHttp;
use crate::error::AppResult;

const WINDOW_MS: i64 = millis(YEAR);
const STATUS_TTL_MS: i64 = millis(times(HOUR, 6));

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct ScheduledSeries {
    pub manga: Manga,
    pub category_ids: Vec<i64>,
    pub estimate: ReleaseEstimate,
}

pub struct GetReleaseSchedule {
    library_repository: Arc<dyn LibraryRepository>,
    status_store: Arc<dyn AniListStatusStore>,
    external_http: Arc<ExternalHttp>,
    cached: Mutex<Option<BTreeMap<i64, StoredStatus>>>,
}

impl GetReleaseSchedule {
    pub fn new(
        library_repository: Arc<dyn LibraryRepository>,
        status_store: Arc<dyn AniListStatusStore>,
        external_http: Arc<ExternalHttp>,
    ) -> Self {
        Self { library_repository, status_store, external_http, cached: Mutex::new(None) }
    }

    pub async fn r#await(&self, refresh: bool) -> AppResult<Vec<ScheduledSeries>> {
        logged(self.as_flow(refresh), || "Release schedule failed to load".to_owned()).await
    }

    pub fn as_flow(&self, refresh: bool) -> Flow<'_, Vec<ScheduledSeries>> {
        Box::pin(async move {
            let now = now_millis();
            let histories = self.library_repository.get_release_history(now - WINDOW_MS).await?;
            let statuses = self.ani_list_statuses(&histories, now, refresh).await;
            Ok(histories
                .into_iter()
                .map(|history| {
                    let status = history.ani_list_id.and_then(|id| statuses.get(&id).copied());
                    let estimate = estimate_release(&history, status, now);
                    ScheduledSeries { manga: history.manga, category_ids: history.category_ids, estimate }
                })
                .collect())
        })
    }

    async fn ani_list_statuses(&self, histories: &[ReleaseHistory], now: i64, refresh: bool) -> BTreeMap<i64, AniListStatus> {
        let mut ids: Vec<i64> = histories.iter().filter_map(|h| h.ani_list_id).collect();
        ids.sort_unstable();
        ids.dedup();
        if ids.is_empty() {
            return BTreeMap::new();
        }
        let mut cached = self.cached.lock().await;
        let mut entries = match cached.as_ref() {
            Some(entries) => entries.clone(),
            None => {
                let store = Arc::clone(&self.status_store);
                blocking(move || store.load()).await.unwrap_or_default()
            }
        };
        let stale: Vec<i64> = ids
            .iter()
            .copied()
            .filter(|id| refresh || entries.get(id).is_none_or(|entry| now - entry.fetched_at >= STATUS_TTL_MS))
            .collect();
        if !stale.is_empty() {
            let found = match self.external_http.client() {
                Ok(client) => AniListStatuses::new(client).lookup(&stale).await,
                Err(err) => Err(err),
            };
            match found {
                Ok(found) => {
                    for id in stale {
                        entries.insert(id, StoredStatus { status: found.get(&id).copied(), fetched_at: now });
                    }
                }
                Err(err) => tracing::warn!("AniList status lookup failed, estimating from chapters only: {err}"),
            }
        }
        let current: BTreeMap<i64, StoredStatus> = entries.into_iter().filter(|(id, _)| ids.binary_search(id).is_ok()).collect();
        if cached.as_ref() != Some(&current) {
            let store = Arc::clone(&self.status_store);
            let saved = current.clone();
            if let Err(err) = blocking_result(move || store.save(&saved)).await {
                tracing::warn!("AniList statuses not saved: {err}");
            }
        }
        let statuses = current.iter().filter_map(|(id, entry)| Some((*id, entry.status?))).collect();
        *cached = Some(current);
        statuses
    }
}
