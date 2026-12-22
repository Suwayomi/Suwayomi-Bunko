use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, PoisonError};

use futures_util::TryStreamExt;
use serde::Serialize;

use crate::core::flow::StreamFlow;
use crate::domain::base::server_subscription::{ServerSubscription, ServiceStatus};
use crate::error::AppError;
use crate::domain::library::model::updater_jobs_info::UpdaterJobsInfo;
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::events::Hub;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, specta::Type, tauri_specta::Event)]
pub struct LibraryUpdateState {
    pub status: ServiceStatus,
    pub jobs_info: UpdaterJobsInfo,
}

pub struct LibraryUpdateService {
    library_repository: Arc<dyn LibraryRepository>,
    server_listeners: Arc<ServerListeners>,
    events: Arc<Hub>,
    state: Mutex<LibraryUpdateState>,
    server: AtomicU64,
}

impl LibraryUpdateService {
    pub fn new(library_repository: Arc<dyn LibraryRepository>, server_listeners: Arc<ServerListeners>, events: Arc<Hub>) -> Self {
        Self { library_repository, server_listeners, events, state: Mutex::new(LibraryUpdateState::default()), server: AtomicU64::new(0) }
    }

    pub fn state(&self) -> LibraryUpdateState {
        *self.state.lock().unwrap_or_else(PoisonError::into_inner)
    }

    pub fn forget_server(&self) {
        self.update(|state| {
            self.server.fetch_add(1, Ordering::Relaxed);
            *state = LibraryUpdateState::default();
        });
    }

    fn update<T>(&self, change: impl FnOnce(&mut LibraryUpdateState) -> T) -> T {
        let mut state = self.state.lock().unwrap_or_else(PoisonError::into_inner);
        let before = *state;
        let result = change(&mut state);
        if *state != before {
            self.events.publish(*state);
        }
        result
    }

    fn store(&self, (server, info): (u64, UpdaterJobsInfo)) -> bool {
        self.update(|state| {
            if self.server.load(Ordering::Relaxed) != server {
                return false;
            }
            let run_ended = state.jobs_info.is_running && !info.is_running;
            *state = LibraryUpdateState { status: ServiceStatus::Running, jobs_info: info };
            run_ended
        })
    }
}

impl ServerSubscription for LibraryUpdateService {
    const NAME: &'static str = "library update status";
    type Update = (u64, UpdaterJobsInfo);

    fn subscription(&self) -> StreamFlow<'_, Self::Update> {
        let server = self.server.load(Ordering::Relaxed);
        Box::pin(self.library_repository.library_update_subscription().map_ok(move |info| (server, info)))
    }

    fn connecting(&self, stalled: bool, _failure: Option<&AppError>) {
        self.update(|state| state.status = if stalled { ServiceStatus::Stopped } else { ServiceStatus::Starting });
    }

    async fn receive(&self, update: Self::Update) {
        let run_ended = self.store(update);
        if run_ended {
            tracing::info!("Library update finished, reloading library data");
            self.server_listeners.update_library();
        }
    }
}

#[cfg(test)]
mod tests {
    use std::collections::VecDeque;

    use futures_util::{stream, StreamExt};

    use super::*;
    use crate::core::flow::Flow;
    use crate::domain::library::model::library_statistics::LibraryStatistics;
    use crate::domain::manga::model::manga::Manga;
    use crate::domain::schedule::release_history::ReleaseHistory;

    struct Scripted(Mutex<VecDeque<Vec<UpdaterJobsInfo>>>);

    impl LibraryRepository for Scripted {
        fn add_manga_to_library(&self, _: i64) -> Flow<'_, ()> {
            unreachable!()
        }
        fn remove_manga_from_library(&self, _: Vec<i64>) -> Flow<'_, ()> {
            unreachable!()
        }
        fn get_library_manga(&self) -> Flow<'_, Vec<Manga>> {
            unreachable!()
        }
        fn get_library_manga_from_source(&self, _: &str) -> Flow<'_, Vec<Manga>> {
            unreachable!()
        }
        fn get_library_manga_with_title(&self, _: String) -> Flow<'_, Vec<Manga>> {
            unreachable!()
        }
        fn get_release_history(&self, _: i64) -> Flow<'_, Vec<ReleaseHistory>> {
            unreachable!()
        }
        fn get_statistics(&self) -> Flow<'_, LibraryStatistics> {
            unreachable!()
        }
        fn library_update_subscription(&self) -> StreamFlow<'_, UpdaterJobsInfo> {
            let updates = self.0.lock().unwrap().pop_front().unwrap();
            Box::pin(stream::iter(updates.into_iter().map(Ok)))
        }
    }

    fn scripted<const N: usize>(subscriptions: [Vec<UpdaterJobsInfo>; N]) -> LibraryUpdateService {
        let events = Arc::new(Hub::default());
        let server_listeners = Arc::new(ServerListeners::new(Arc::clone(&events)));
        LibraryUpdateService::new(Arc::new(Scripted(Mutex::new(subscriptions.into()))), server_listeners, events)
    }

    async fn next<T>(subscription: &mut StreamFlow<'_, T>) -> T {
        subscription.next().await.unwrap().unwrap()
    }

    fn jobs(is_running: bool, finished_jobs: i32) -> UpdaterJobsInfo {
        UpdaterJobsInfo { is_running, finished_jobs, total_jobs: 20, ..UpdaterJobsInfo::default() }
    }

    #[tokio::test]
    async fn a_run_ends_once_it_no_longer_runs() {
        let service = scripted([vec![jobs(true, 19), jobs(false, 20), jobs(false, 20)]]);
        let mut updates = service.subscription();
        assert!(!service.store(next(&mut updates).await));
        assert!(service.store(next(&mut updates).await));
        assert!(!service.store(next(&mut updates).await));
        assert_eq!(service.state(), LibraryUpdateState { status: ServiceStatus::Running, jobs_info: jobs(false, 20) });
    }

    #[tokio::test]
    async fn after_a_switch_the_old_servers_run_is_forgotten_and_does_not_end() {
        let service = scripted([vec![jobs(true, 5), jobs(true, 6)], vec![jobs(false, 0)]]);
        let mut old = service.subscription();
        service.receive(next(&mut old).await).await;
        assert!(service.state().jobs_info.is_running);
        let late = next(&mut old).await;

        service.forget_server();
        assert_eq!(service.state(), LibraryUpdateState::default());
        service.receive(late).await;
        assert_eq!(service.state(), LibraryUpdateState::default());

        let mut new = service.subscription();
        assert!(!service.store(next(&mut new).await));
        assert_eq!(service.state(), LibraryUpdateState { status: ServiceStatus::Running, jobs_info: jobs(false, 0) });
    }
}
