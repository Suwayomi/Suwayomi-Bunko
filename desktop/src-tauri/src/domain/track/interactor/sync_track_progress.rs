use std::collections::BTreeSet;
use std::sync::{Arc, Mutex, PoisonError};

use tokio::sync::Notify;

use crate::core::once::StartOnce;
use crate::domain::track::service::track_repository::TrackRepository;

pub struct SyncTrackProgress {
    track_repository: Arc<dyn TrackRepository>,
    pending: Mutex<BTreeSet<i64>>,
    wake: Notify,
    started: StartOnce,
}

impl SyncTrackProgress {
    pub fn new(track_repository: Arc<dyn TrackRepository>) -> Self {
        Self { track_repository, pending: Mutex::new(BTreeSet::new()), wake: Notify::new(), started: StartOnce::default() }
    }

    pub fn start(self: &Arc<Self>) {
        if self.started.claim().is_none() {
            return;
        }
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            loop {
                this.wake.notified().await;
                while let Some(manga_id) = this.next() {
                    if let Err(err) = this.track_repository.sync_progress(manga_id).await {
                        tracing::warn!("Tracker progress sync failed for manga {manga_id}: {err}");
                    }
                }
            }
        });
    }

    pub fn request(&self, manga_ids: &[i64]) {
        let ids: Vec<i64> = manga_ids.iter().copied().filter(|id| *id >= 0).collect();
        if ids.is_empty() {
            return;
        }
        self.pending.lock().unwrap_or_else(PoisonError::into_inner).extend(ids);
        self.wake.notify_one();
    }

    fn next(&self) -> Option<i64> {
        self.pending.lock().unwrap_or_else(PoisonError::into_inner).pop_first()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::flow::Flow;
    use crate::domain::track::model::tracking::{TrackRecord, TrackSearch, TrackUpdate, Tracker};

    struct NoServer;

    impl TrackRepository for NoServer {
        fn trackers(&self) -> Flow<'_, Vec<Tracker>> {
            unreachable!()
        }
        fn records(&self, _: i64) -> Flow<'_, Vec<TrackRecord>> {
            unreachable!()
        }
        fn search(&self, _: i32, _: String) -> Flow<'_, Vec<TrackSearch>> {
            unreachable!()
        }
        fn bind(&self, _: i64, _: i32, _: i64) -> Flow<'_, TrackRecord> {
            unreachable!()
        }
        fn update(&self, _: i32, _: TrackUpdate) -> Flow<'_, Option<TrackRecord>> {
            unreachable!()
        }
        fn sync_progress(&self, _: i64) -> Flow<'_, ()> {
            unreachable!()
        }
        fn unbind(&self, _: i32, _: bool) -> Flow<'_, ()> {
            unreachable!()
        }
        fn login_oauth(&self, _: i32, _: String) -> Flow<'_, bool> {
            unreachable!()
        }
        fn login_credentials(&self, _: i32, _: String, _: String) -> Flow<'_, bool> {
            unreachable!()
        }
        fn logout(&self, _: i32) -> Flow<'_, ()> {
            unreachable!()
        }
    }

    #[test]
    fn a_read_of_untracked_titles_queues_no_track_progress() {
        let sync = SyncTrackProgress::new(Arc::new(NoServer));
        sync.request(&[]);
        assert_eq!(sync.next(), None);
        sync.request(&[4, 2, 4]);
        assert_eq!((sync.next(), sync.next(), sync.next()), (Some(2), Some(4), None));
    }
}
