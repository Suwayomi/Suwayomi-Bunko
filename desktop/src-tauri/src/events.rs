use std::collections::VecDeque;
use std::sync::{Arc, Mutex, PoisonError};

use serde::Serialize;
use tauri::{AppHandle, Emitter, Runtime};
use tokio::sync::{watch, Notify};

use crate::core::cadence::FRAME;
use crate::domain::download::service::download_service::DownloadServiceChanged;
use crate::domain::library::service::library_update_service::LibraryUpdateState;
use crate::domain::manga::accent::cover_accents::CoverAccentsChanged;
use crate::domain::offline::offline_chapters::{OfflineFailure, OfflineStatesChanged};
use crate::domain::reader::reader_progress_sync::SyncStatus;
use crate::domain::track::tracker_oauth::TrackerOAuthResult;
use crate::domain::updates::model::github_release::GithubRelease;
use crate::state::{AppSettings, AppState};

const ONCE_PER_FRAME: usize = 64;
const ONCE_CAP: usize = 1024;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Policy {
    Latest,
    Merge,
    Once,
}

trait Coalesce: Sized {
    const POLICY: Policy;
    fn merge(&mut self, next: Self) {
        *self = next;
    }
}

macro_rules! events {
    ($($variant:ident($ty:ty)),+ $(,)?) => {
        #[derive(Debug, Clone, PartialEq)]
        pub enum Event {
            $($variant($ty),)+
        }

        #[derive(Clone, Copy)]
        enum Slot {
            $($variant,)+
        }

        const SLOTS: usize = [$(Slot::$variant),+].len();

        $(impl From<$ty> for Event {
            fn from(payload: $ty) -> Self {
                Self::$variant(payload)
            }
        })+

        impl Event {
            pub const fn name(&self) -> &'static str {
                match self {
                    $(Self::$variant(_) => <$ty as tauri_specta::Event>::NAME,)+
                }
            }

            fn slot(&self) -> usize {
                match self {
                    $(Self::$variant(_) => Slot::$variant as usize,)+
                }
            }

            fn policy(&self) -> Policy {
                match self {
                    $(Self::$variant(_) => <$ty as Coalesce>::POLICY,)+
                }
            }

            fn merge(&mut self, next: Self) {
                match (self, next) {
                    $((Self::$variant(current), Self::$variant(next)) => current.merge(next),)+
                    (current, next) => *current = next,
                }
            }

            fn emit<R: Runtime>(&self, app: &impl Emitter<R>) -> tauri::Result<()> {
                match self {
                    $(Self::$variant(payload) => app.emit(self.name(), payload),)+
                }
            }

            #[cfg(test)]
            fn wire(&self) -> String {
                match self {
                    $(Self::$variant(payload) => format!("{} {}", self.name(), serde_json::to_string(payload).unwrap_or_default()),)+
                }
            }
        }

        pub fn collect() -> tauri_specta::Events {
            tauri_specta::collect_events![$($ty),+]
        }
    };
}

events! {
    Settings(SettingsChanged),
    Server(ServerStatus),
    Library(LibraryChanged),
    Toast(Toast),
    Sync(SyncStatus),
    Downloads(DownloadServiceChanged),
    LibraryUpdates(LibraryUpdateState),
    Offline(OfflineStatesChanged),
    OfflineFailed(OfflineFailure),
    AppUpdate(AppUpdateFound),
    Exit(ExitRequested),
    TrackerOAuth(TrackerOAuthResult),
    CoverAccents(CoverAccentsChanged),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
pub struct ExitRequested {
    pub confirm: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
pub struct AppUpdateFound {
    pub release: GithubRelease,
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type, tauri_specta::Event)]
pub struct SettingsChanged(pub Box<AppSettings>);

#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize, specta::Type, tauri_specta::Event)]
pub struct ServerStatus {
    pub offline: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
#[serde(tag = "scope", rename_all = "snake_case")]
pub enum LibraryChanged {
    All,
    Manga { ids: Vec<i64> },
    CategoryManga { ids: Vec<i64> },
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
pub struct Toast {
    pub title: String,
    pub detail: Option<String>,
    pub ok: bool,
}

impl Toast {
    pub fn ok(title: &'static str) -> Self {
        Self { title: title.to_owned(), detail: None, ok: true }
    }

    pub fn error(title: &'static str, detail: &'static str) -> Self {
        Self { title: title.to_owned(), detail: Some(detail.to_owned()), ok: false }
    }
}

impl Coalesce for LibraryChanged {
    const POLICY: Policy = Policy::Merge;
    fn merge(&mut self, next: Self) {
        match (self, next) {
            (Self::Manga { ids }, Self::Manga { ids: next }) | (Self::CategoryManga { ids }, Self::CategoryManga { ids: next }) => {
                ids.extend(next);
                ids.sort_unstable();
                ids.dedup();
            }
            (current, _) => *current = Self::All,
        }
    }
}

impl Coalesce for DownloadServiceChanged {
    const POLICY: Policy = Policy::Merge;
    fn merge(&mut self, next: Self) {
        self.revision = next.revision;
        self.status = next.status;
        self.downloader_status = next.downloader_status;
        self.queue.merge(next.queue);
    }
}

impl Coalesce for OfflineStatesChanged {
    const POLICY: Policy = Policy::Merge;
    fn merge(&mut self, next: Self) {
        OfflineStatesChanged::merge(self, next);
    }
}

impl Coalesce for CoverAccentsChanged {
    const POLICY: Policy = Policy::Merge;
    fn merge(&mut self, next: Self) {
        self.ids.extend(next.ids);
        self.ids.sort_unstable();
        self.ids.dedup();
    }
}

macro_rules! policy {
    ($policy:ident: $($ty:ty),+) => {
        $(impl Coalesce for $ty {
            const POLICY: Policy = Policy::$policy;
        })+
    };
}

policy!(Latest: SettingsChanged, ServerStatus, SyncStatus, LibraryUpdateState);
policy!(Once: Toast, OfflineFailure, AppUpdateFound, ExitRequested, TrackerOAuthResult);

#[derive(Debug)]
pub struct Pending {
    slots: [Option<Event>; SLOTS],
    once: VecDeque<Event>,
    refused: usize,
}

impl Default for Pending {
    fn default() -> Self {
        Self { slots: std::array::from_fn(|_| None), once: VecDeque::new(), refused: 0 }
    }
}

impl Pending {
    pub fn push(&mut self, event: Event) {
        if event.policy() == Policy::Once {
            self.queue(event);
            return;
        }
        match &mut self.slots[event.slot()] {
            Some(current) => current.merge(event),
            empty => *empty = Some(event),
        }
    }

    fn queue(&mut self, event: Event) {
        if self.once.len() < ONCE_CAP {
            self.once.push_back(event);
            return;
        }
        if self.refused == 0 {
            tracing::warn!("Notification queue full ({ONCE_CAP} waiting); refusing new ones until it drains");
        }
        self.refused += 1;
    }

    pub fn drain(&mut self, budget: usize) -> Vec<Event> {
        if self.refused > 0 && budget > 0 {
            tracing::warn!("Dropped {} notifications while the queue was full", std::mem::take(&mut self.refused));
            self.once.push_back(overflow_notice().into());
        }
        let n = budget.min(self.once.len());
        let slots = self.slots.iter_mut().filter_map(Option::take);
        slots.chain(self.once.drain(..n)).collect()
    }

    fn backlog(&self) -> usize {
        self.once.len()
    }
}

fn overflow_notice() -> Toast {
    Toast::error("Notifications dropped", "Too many came at once, so some weren't shown")
}

#[derive(Default)]
pub struct Hub {
    pending: Mutex<Pending>,
    wake: Notify,
}

impl Hub {
    pub fn publish(&self, event: impl Into<Event>) {
        self.stage(event.into());
        self.wake.notify_one();
    }

    fn stage(&self, event: Event) {
        self.pending.lock().unwrap_or_else(PoisonError::into_inner).push(event);
    }

    fn take(&self, budget: usize) -> (Vec<Event>, bool) {
        let mut pending = self.pending.lock().unwrap_or_else(PoisonError::into_inner);
        let batch = pending.drain(budget);
        (batch, pending.backlog() > 0)
    }
}

pub fn spawn_pump(app: AppHandle, state: Arc<AppState>, offline: watch::Receiver<bool>) {
    tauri::async_runtime::spawn(async move {
        pump(&state, offline, |event| {
            if let Err(err) = event.emit(&app) {
                tracing::warn!("Could not emit '{}': {err}", event.name());
            }
        })
        .await;
    });
}

async fn pump(state: &AppState, mut offline: watch::Receiver<bool>, mut deliver: impl FnMut(&Event)) {
    let mut shutdown = state.subscribe_shutdown();
    let mut backlog = false;
    loop {
        let mut offline_seen = false;
        let stop = if backlog {
            !matches!(shutdown.try_recv(), Err(tokio::sync::broadcast::error::TryRecvError::Empty))
        } else {
            tokio::select! {
                () = state.events.wake.notified() => false,
                changed = offline.changed() => {
                    offline_seen = changed.is_ok();
                    false
                }
                _ = shutdown.recv() => true,
            }
        };
        if offline_seen || offline.has_changed().unwrap_or(false) {
            let value = *offline.borrow_and_update();
            state.events.stage(ServerStatus { offline: value }.into());
        }
        let (batch, more) = state.events.take(if stop { usize::MAX } else { ONCE_PER_FRAME });
        batch.iter().for_each(&mut deliver);
        if stop {
            break;
        }
        backlog = more;
        tokio::time::sleep(FRAME).await;
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::state::{AppPaths, AppSettings};

    fn drained(events: impl IntoIterator<Item = Event>) -> Vec<Event> {
        let mut pending = Pending::default();
        events.into_iter().for_each(|e| pending.push(e));
        pending.drain(usize::MAX)
    }

    fn toast(title: &str) -> Toast {
        Toast { title: title.to_owned(), detail: None, ok: true }
    }

    #[test]
    fn manga_invalidations_merge_sorted_and_deduplicated() {
        let out = drained([
            LibraryChanged::Manga { ids: vec![3, 1] }.into(),
            LibraryChanged::Manga { ids: vec![2, 3] }.into(),
        ]);
        assert_eq!(out, vec![Event::Library(LibraryChanged::Manga { ids: vec![1, 2, 3] })]);
    }

    #[test]
    fn download_changes_merge_in_one_slot_with_the_newest_status() {
        use crate::domain::base::server_subscription::ServiceStatus;
        use crate::domain::download::model::downloader_status::DownloaderState;
        use crate::domain::download::service::download_service::QueueChange;
        let change = |revision, status, queue| DownloadServiceChanged { revision, status, downloader_status: DownloaderState::Started, queue };
        let out = drained([
            change(1, ServiceStatus::Starting, QueueChange::Whole { queue: Vec::new() }).into(),
            change(2, ServiceStatus::Running, QueueChange::Same).into(),
        ]);
        assert_eq!(out, vec![Event::Downloads(change(2, ServiceStatus::Running, QueueChange::Whole { queue: Vec::new() }))]);
    }

    #[test]
    fn whole_library_invalidation_supersedes_titles_in_either_order() {
        for events in [
            [LibraryChanged::All.into(), LibraryChanged::Manga { ids: vec![1] }.into()],
            [LibraryChanged::Manga { ids: vec![1] }.into(), LibraryChanged::All.into()],
        ] {
            assert_eq!(drained(events), vec![Event::Library(LibraryChanged::All)]);
        }
    }

    #[test]
    fn latest_value_events_keep_the_newest_and_one_shots_follow_in_order() {
        let out = drained([
            Toast::ok("a").into(),
            ServerStatus { offline: true }.into(),
            Toast::ok("b").into(),
            ServerStatus { offline: false }.into(),
        ]);
        assert_eq!(
            out,
            vec![
                Event::Server(ServerStatus { offline: false }),
                Event::Toast(Toast::ok("a")),
                Event::Toast(Toast::ok("b")),
            ]
        );
    }

    #[test]
    fn one_shots_beyond_the_frame_budget_carry_over_in_order() {
        let mut pending = Pending::default();
        for i in 0..(ONCE_PER_FRAME + 3) {
            pending.push(toast(&i.to_string()).into());
        }
        assert_eq!(pending.drain(ONCE_PER_FRAME).len(), ONCE_PER_FRAME);
        let rest = pending.drain(ONCE_PER_FRAME);
        assert_eq!(rest.len(), 3);
        assert_eq!(rest[0], Event::Toast(toast(&ONCE_PER_FRAME.to_string())));
    }

    #[test]
    fn a_full_queue_refuses_newcomers_and_says_so() {
        let mut pending = Pending::default();
        for i in 0..(ONCE_CAP + 5) {
            pending.push(toast(&i.to_string()).into());
        }
        let all = pending.drain(usize::MAX);
        assert_eq!(all.len(), ONCE_CAP + 1);
        assert!(matches!(all.last(), Some(Event::Toast(t)) if !t.ok));
    }

    #[test]
    fn payloads_serialize_to_the_contract() {
        assert_eq!(
            Event::from(LibraryChanged::Manga { ids: vec![4] }).wire(),
            r#"library-changed {"scope":"manga","ids":[4]}"#
        );
        assert_eq!(Event::from(ServerStatus { offline: true }).wire(), r#"server-status {"offline":true}"#);
    }

    #[tokio::test(start_paused = true)]
    async fn offline_changes_and_shutdown_flush_through_the_pump() {
        let root = crate::core::files::TestDir::new("events");
        let state = Arc::new(AppState::new(AppPaths::under(&root), AppSettings::default()));
        let (tx, rx) = watch::channel(false);
        let seen = Arc::new(Mutex::new(Vec::new()));
        let sink = Arc::clone(&seen);
        let running = Arc::clone(&state);
        let task = tokio::spawn(async move {
            pump(&running, rx, |e| sink.lock().unwrap_or_else(PoisonError::into_inner).push(e.clone())).await;
        });
        tx.send_replace(true);
        tokio::time::sleep(FRAME * 2).await;
        state.events.publish(Toast::ok("bye"));
        state.trigger_shutdown();
        task.await.unwrap();
        let seen = seen.lock().unwrap_or_else(PoisonError::into_inner).clone();
        assert_eq!(
            seen,
            vec![Event::Server(ServerStatus { offline: true }), Event::Toast(Toast::ok("bye"))]
        );
    }
}
