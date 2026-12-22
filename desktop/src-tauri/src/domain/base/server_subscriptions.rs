use std::sync::{Arc, Mutex, PoisonError};
use std::time::Duration;

use futures_util::StreamExt;
use tauri::async_runtime::JoinHandle;
use tokio::sync::watch;
use tokio::time::Instant;

use crate::core::cadence::{Backoff, RECONNECT};
use crate::core::once::StartOnce;
use crate::domain::base::server_subscription::ServerSubscription;
use crate::domain::download::service::download_service::DownloadService;
use crate::domain::library::service::library_update_service::LibraryUpdateService;
use crate::domain::server::server_reachability::ServerReachability;

pub struct ServerSubscriptions {
    download_service: Arc<DownloadService>,
    library_update_service: Arc<LibraryUpdateService>,
    reachability: Arc<ServerReachability>,
    started: StartOnce,
    downloads: Mutex<Option<JoinHandle<()>>>,
    library_updates: Mutex<Option<JoinHandle<()>>>,
}

impl ServerSubscriptions {
    pub fn new(
        download_service: Arc<DownloadService>,
        library_update_service: Arc<LibraryUpdateService>,
        reachability: Arc<ServerReachability>,
    ) -> Self {
        Self {
            download_service,
            library_update_service,
            reachability,
            started: StartOnce::default(),
            downloads: Mutex::new(None),
            library_updates: Mutex::new(None),
        }
    }

    pub fn start(&self) {
        if self.started.claim().is_none() {
            return;
        }
        self.restart_all();
    }

    pub fn restart_all(&self) {
        self.restart_downloads();
        self.restart_library_updates();
    }

    pub fn restart_downloads(&self) {
        self.keep_subscribed(&self.downloads, Arc::clone(&self.download_service));
    }

    pub fn restart_library_updates(&self) {
        self.keep_subscribed(&self.library_updates, Arc::clone(&self.library_update_service));
    }

    fn keep_subscribed<S: ServerSubscription + 'static>(&self, slot: &Mutex<Option<JoinHandle<()>>>, service: Arc<S>) {
        if !self.started.claimed() {
            return;
        }
        let reachability = Arc::clone(&self.reachability);
        let task = tauri::async_runtime::spawn(async move {
            tracing::info!("Starting {} subscription", S::NAME);
            keep_open(&*service, &reachability, RECONNECT).await;
        });
        let previous = slot.lock().unwrap_or_else(PoisonError::into_inner).replace(task);
        if let Some(previous) = previous {
            previous.abort();
        }
    }
}

pub async fn keep_open<S: ServerSubscription>(service: &S, reachability: &ServerReachability, policy: Backoff) -> ! {
    let mut offline = reachability.offline();
    let mut failures: u32 = 0;
    let mut down_since = None;
    service.connecting(false, None);
    loop {
        let mut failure = None;
        let mut updates = service.subscription();
        while let Some(update) = updates.next().await {
            match update {
                Ok(update) => {
                    failures = 0;
                    down_since = None;
                    reachability.report_reachable();
                    service.receive(update).await;
                }
                Err(err) => {
                    failure = Some(err);
                    break;
                }
            }
        }
        drop(updates);
        let wait = policy.jittered(failures);
        failures = failures.saturating_add(1);
        let reason = failure.as_ref().map_or_else(|| "it ended".to_owned(), ToString::to_string);
        if failures == 1 {
            tracing::warn!("{} dropped ({reason}), reconnecting in {wait:?}", S::NAME);
        } else {
            tracing::debug!("{} dropped again ({reason}), reconnecting in {wait:?}", S::NAME);
        }
        let stall_at = *down_since.get_or_insert_with(Instant::now) + policy.until_cap();
        let stalled = Instant::now() >= stall_at;
        service.connecting(stalled, failure.as_ref());
        let pause = pause(&mut offline, policy.cap, wait);
        tokio::pin!(pause);
        if !stalled {
            tokio::select! {
                biased;
                () = &mut pause => continue,
                () = tokio::time::sleep_until(stall_at) => service.connecting(true, failure.as_ref()),
            }
        }
        pause.await;
    }
}

async fn pause(offline: &mut watch::Receiver<bool>, cap: Duration, wait: Duration) {
    if *offline.borrow_and_update() {
        let closed = matches!(tokio::time::timeout(cap, offline.wait_for(|offline| !offline)).await, Ok(Err(_)));
        if closed {
            tokio::time::sleep(wait).await;
        }
    } else {
        tokio::time::sleep(wait).await;
    }
}

#[cfg(test)]
mod tests {
    use std::collections::VecDeque;

    use futures_util::stream;

    use super::*;
    use crate::core::flow::StreamFlow;
    use crate::core::time::{times, SECOND};
    use crate::error::AppError;

    const POLICY: Backoff = Backoff { first: SECOND, cap: times(SECOND, 8), spread: 0 };

    struct Scripted {
        start: Instant,
        pending: Mutex<VecDeque<(u32, bool)>>,
        opened: Mutex<Vec<u64>>,
        states: Mutex<Vec<&'static str>>,
        received: Mutex<u32>,
    }

    impl Scripted {
        fn new(scripts: &[(u32, bool)]) -> Self {
            Self {
                start: Instant::now(),
                pending: Mutex::new(scripts.iter().copied().collect()),
                opened: Mutex::new(Vec::new()),
                states: Mutex::new(Vec::new()),
                received: Mutex::new(0),
            }
        }

        fn opened(&self) -> Vec<u64> {
            self.opened.lock().unwrap().clone()
        }

        fn states(&self) -> Vec<&'static str> {
            self.states.lock().unwrap().clone()
        }
    }

    impl ServerSubscription for Scripted {
        const NAME: &'static str = "test";
        type Update = ();

        fn subscription(&self) -> StreamFlow<'_, ()> {
            let at = u64::try_from(self.start.elapsed().as_millis()).unwrap();
            self.opened.lock().unwrap().push(at);
            let (items, fails) = self.pending.lock().unwrap().pop_front().unwrap_or((0, true));
            let mut answers: Vec<Result<(), AppError>> = (0..items).map(|_| Ok(())).collect();
            if fails {
                answers.push(Err(AppError::Server("down".to_owned())));
            }
            Box::pin(stream::iter(answers))
        }

        async fn receive(&self, (): ()) {
            *self.received.lock().unwrap() += 1;
        }

        fn connecting(&self, stalled: bool, failure: Option<&AppError>) {
            let state = match (stalled, failure) {
                (true, _) => "stopped",
                (false, Some(_)) => "retrying",
                (false, None) => "starting",
            };
            self.states.lock().unwrap().push(state);
        }
    }

    fn run(service: &Arc<Scripted>, reachability: &Arc<ServerReachability>) -> tokio::task::JoinHandle<()> {
        let (service, reachability) = (Arc::clone(service), Arc::clone(reachability));
        tokio::spawn(async move { keep_open(&*service, &reachability, POLICY).await })
    }

    fn offline_server() -> Arc<ServerReachability> {
        let reachability = Arc::new(ServerReachability::default());
        reachability.report_unreachable();
        reachability
    }

    async fn advance(ms: u64) {
        tokio::time::sleep(Duration::from_millis(ms)).await;
    }

    #[tokio::test(start_paused = true)]
    async fn a_dropped_subscription_reopens_after_each_wait_and_shows_as_stopped_once_the_wait_reaches_the_cap() {
        let service = Arc::new(Scripted::new(&[]));
        let job = run(&service, &Arc::new(ServerReachability::default()));
        advance((1 + 2 + 4 + 8 + 8) * 1_000 + 1).await;
        job.abort();
        assert_eq!(service.opened(), [0, 1_000, 3_000, 7_000, 15_000, 23_000]);
        assert_eq!(service.states()[..6], ["starting", "retrying", "retrying", "retrying", "stopped", "stopped"]);
    }

    #[tokio::test(start_paused = true)]
    async fn an_item_resets_the_count_and_a_subscription_that_just_ends_is_reopened_too() {
        let service = Arc::new(Scripted::new(&[(0, true), (0, true), (3, false), (0, true)]));
        let job = run(&service, &Arc::new(ServerReachability::default()));
        advance((1 + 2 + 1 + 2) * 1_000 + 1).await;
        job.abort();
        assert_eq!(service.opened(), [0, 1_000, 3_000, 4_000, 6_000]);
        assert_eq!(*service.received.lock().unwrap(), 3);
        assert_eq!(service.states()[..4], ["starting", "retrying", "retrying", "starting"]);
    }

    #[tokio::test(start_paused = true)]
    async fn while_the_server_is_offline_it_waits_for_it_instead_of_the_backoff() {
        let reachability = offline_server();
        let service = Arc::new(Scripted::new(&[]));
        let job = run(&service, &reachability);
        advance(5_000).await;
        assert_eq!(service.opened(), [0]);
        reachability.report_reachable();
        advance(1).await;
        assert_eq!(service.opened(), [0, 5_000]);
        reachability.report_unreachable();
        let cap = u64::try_from(POLICY.cap.as_millis()).unwrap();
        advance(2_000 + cap).await;
        job.abort();
        assert_eq!(service.opened(), [0, 5_000, 7_000, 7_000 + cap]);
        assert_eq!(service.states(), ["starting", "retrying", "retrying", "stopped", "stopped"]);
    }

    #[tokio::test(start_paused = true)]
    async fn the_stop_shows_when_the_outage_reaches_the_backoff_span_even_in_the_middle_of_a_wait() {
        let service = Arc::new(Scripted::new(&[]));
        let job = run(&service, &offline_server());
        let span = u64::try_from(POLICY.until_cap().as_millis()).unwrap();
        advance(span - 1).await;
        assert_eq!(service.states(), ["starting", "retrying"]);
        advance(2).await;
        assert_eq!(service.states(), ["starting", "retrying", "stopped"]);
        job.abort();
    }

    #[tokio::test(start_paused = true)]
    async fn a_server_known_to_be_offline_shows_as_stopped_after_as_long_as_the_backoff_takes_to_reach_its_cap() {
        let service = Arc::new(Scripted::new(&[]));
        let job = run(&service, &offline_server());
        let cap = u64::try_from(POLICY.cap.as_millis()).unwrap();
        advance(cap * 2 + 1).await;
        job.abort();
        assert_eq!(service.opened(), [0, cap, cap * 2]);
        assert_eq!(service.states(), ["starting", "retrying", "stopped", "stopped", "stopped"]);
    }

    #[tokio::test(start_paused = true)]
    async fn an_update_tells_the_app_the_server_is_back() {
        let reachability = offline_server();
        let service = Arc::new(Scripted::new(&[(1, false)]));
        let job = run(&service, &reachability);
        advance(1).await;
        job.abort();
        assert!(!reachability.is_offline());
    }
}
