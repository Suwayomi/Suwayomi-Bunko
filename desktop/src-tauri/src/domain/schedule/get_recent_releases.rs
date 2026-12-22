use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::core::time::now_millis;
use crate::domain::schedule::release_activity::QUIET_AFTER_MS;
use crate::domain::schedule::release_history::ReleaseHistory;
use crate::error::AppResult;

pub const WINDOW_MS: i64 = QUIET_AFTER_MS;

pub struct GetRecentReleases {
    library_repository: Arc<dyn LibraryRepository>,
}

impl GetRecentReleases {
    pub fn new(library_repository: Arc<dyn LibraryRepository>) -> Self {
        Self { library_repository }
    }

    pub async fn r#await(&self) -> AppResult<Vec<ReleaseHistory>> {
        logged(self.as_flow(), || "Recent releases failed to load".to_owned()).await
    }

    pub fn as_flow(&self) -> Flow<'_, Vec<ReleaseHistory>> {
        Box::pin(async move {
            let since = now_millis() - WINDOW_MS;
            self.library_repository.get_release_history(since).await
        })
    }
}
