use std::collections::{btree_map, BTreeMap, HashMap};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use futures_util::stream::{self, StreamExt};
use serde::Serialize;
use tokio::sync::{watch, Semaphore};

use super::offline_chapter_store::{OfflineChapterMeta, OfflineChapterStore};
use crate::domain::chapter::interactor::get_chapter_pages::GetChapterPages;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::manga::model::manga::Manga;
use crate::core::blocking::{blocking, blocking_result};
use crate::core::budget::MAX_IMAGE_BYTES;
use crate::core::cadence::OFFLINE_PAGE_RETRY;
use crate::core::once::StartOnce;
use crate::domain::server::bounded_read::read_bytes_capped;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::http_client::{Call, Http};
use crate::error::{AppError, AppResult};
use crate::events::Hub;

const PAGE_WORKERS: usize = 3;
const TOAST_WINDOW: Duration = Duration::from_secs(30);

#[derive(Debug, Clone, Copy, PartialEq, Serialize, specta::Type)]
#[serde(tag = "kind")]
pub enum OfflineState {
    Downloading { progress: f32 },
    Downloaded,
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type)]
pub struct OfflineChapterState {
    pub chapter_id: i64,
    pub manga_id: i64,
    pub state: OfflineState,
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type)]
pub struct OfflineStates {
    pub revision: u64,
    pub chapters: Vec<OfflineChapterState>,
}

#[derive(Debug, Clone, PartialEq, Default, Serialize, specta::Type, tauri_specta::Event)]
pub struct OfflineStatesChanged {
    pub revision: u64,
    pub cleared: bool,
    pub changed: Vec<OfflineChapterState>,
    pub removed: Vec<i64>,
}

impl OfflineStatesChanged {
    pub fn merge(&mut self, next: Self) {
        self.revision = next.revision;
        if next.cleared {
            *self = next;
            return;
        }
        for state in next.changed {
            self.removed.retain(|&id| id != state.chapter_id);
            match self.changed.iter_mut().find(|it| it.chapter_id == state.chapter_id) {
                Some(slot) => *slot = state,
                None => self.changed.push(state),
            }
        }
        for id in next.removed {
            self.changed.retain(|it| it.chapter_id != id);
            if !self.removed.contains(&id) {
                self.removed.push(id);
            }
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
pub struct OfflineFailure {
    pub connection: Option<ConnectionError>,
}

struct Running {
    manga_id: i64,
    token: u64,
    job: tauri::async_runtime::JoinHandle<()>,
}

#[derive(Default)]
struct Tracked {
    states: BTreeMap<i64, (i64, OfflineState)>,
    jobs: HashMap<i64, Running>,
    revision: u64,
}

impl Tracked {
    fn state_of(&self, chapter_id: i64) -> Option<OfflineChapterState> {
        self.states.get(&chapter_id).map(|&(manga_id, state)| OfflineChapterState { chapter_id, manga_id, state })
    }
}

pub type CachedPage = Box<dyn Fn(&str) -> Option<PathBuf> + Send + Sync>;

pub struct OfflineChapters {
    pub store: Arc<OfflineChapterStore>,
    get_chapter_pages: Arc<GetChapterPages>,
    cached_page: CachedPage,
    http: Arc<Http>,
    events: Arc<Hub>,
    chapter_gate: Semaphore,
    cleanups: watch::Sender<usize>,
    tracked: Mutex<Tracked>,
    tokens: AtomicU64,
    last_toast: Mutex<Option<(Option<ConnectionError>, Instant)>>,
    started: StartOnce,
}

struct JobGuard {
    this: Arc<OfflineChapters>,
    chapter_id: i64,
    token: u64,
}

impl Drop for JobGuard {
    fn drop(&mut self) {
        let mut tracked = self.this.lock();
        if tracked.jobs.get(&self.chapter_id).is_some_and(|r| r.token == self.token) {
            tracked.jobs.remove(&self.chapter_id);
        }
    }
}

impl OfflineChapters {
    pub fn new(
        store: Arc<OfflineChapterStore>,
        get_chapter_pages: Arc<GetChapterPages>,
        cached_page: CachedPage,
        http: Arc<Http>,
        events: Arc<Hub>,
    ) -> Self {
        Self {
            store,
            get_chapter_pages,
            cached_page,
            http,
            events,
            chapter_gate: Semaphore::new(1),
            cleanups: watch::Sender::new(0),
            tracked: Mutex::new(Tracked::default()),
            tokens: AtomicU64::new(0),
            last_toast: Mutex::new(None),
            started: StartOnce::default(),
        }
    }

    fn lock(&self) -> MutexGuard<'_, Tracked> {
        self.tracked.lock().unwrap_or_else(PoisonError::into_inner)
    }

    pub fn start(self: &Arc<Self>) {
        if self.started.claim().is_none() {
            return;
        }
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            let store = Arc::clone(&this.store);
            let Ok(on_disk) = blocking(move || store.all()).await else {
                return;
            };
            let mut tracked = this.lock();
            let mut changed = Vec::new();
            for meta in on_disk {
                if let btree_map::Entry::Vacant(entry) = tracked.states.entry(meta.chapter.id) {
                    entry.insert((meta.chapter.manga_id, OfflineState::Downloaded));
                    changed.push(meta.chapter.id);
                }
            }
            this.publish(&mut tracked, &changed, Vec::new(), false);
        });
    }

    pub fn states(&self) -> OfflineStates {
        let tracked = self.lock();
        OfflineStates {
            revision: tracked.revision,
            chapters: tracked
                .states
                .iter()
                .map(|(&chapter_id, &(manga_id, state))| OfflineChapterState { chapter_id, manga_id, state })
                .collect(),
        }
    }

    pub fn downloaded_ids(&self) -> std::collections::HashSet<i64> {
        self.lock().states.iter().filter(|(_, (_, state))| *state == OfflineState::Downloaded).map(|(&id, _)| id).collect()
    }

    fn publish(&self, tracked: &mut Tracked, changed: &[i64], removed: Vec<i64>, cleared: bool) {
        if changed.is_empty() && removed.is_empty() && !cleared {
            return;
        }
        tracked.revision += 1;
        let changed = changed.iter().filter_map(|&id| tracked.state_of(id)).collect();
        self.events.publish(OfflineStatesChanged { revision: tracked.revision, cleared, changed, removed });
    }

    pub fn download(self: &Arc<Self>, manga: Manga, chapters: Vec<Chapter>) {
        let manga = Arc::new(manga);
        let mut tracked = self.lock();
        let mut added = Vec::new();
        for chapter in chapters {
            if tracked.states.contains_key(&chapter.id) {
                continue;
            }
            added.push(chapter.id);
            tracked.states.insert(chapter.id, (chapter.manga_id, OfflineState::Downloading { progress: 0.0 }));
            let token = self.tokens.fetch_add(1, Ordering::Relaxed);
            let guard = JobGuard { this: Arc::clone(self), chapter_id: chapter.id, token };
            let manga = Arc::clone(&manga);
            let manga_id = chapter.manga_id;
            let chapter_id = chapter.id;
            let job = tauri::async_runtime::spawn(async move {
                let this = Arc::clone(&guard.this);
                this.run(&manga, chapter).await;
                drop(guard);
            });
            tracked.jobs.insert(chapter_id, Running { manga_id, token, job });
        }
        self.publish(&mut tracked, &added, Vec::new(), false);
    }

    pub fn delete(self: &Arc<Self>, chapters: Vec<(i64, i64)>) {
        {
            let mut tracked = self.lock();
            let mut removed = Vec::new();
            for &(chapter_id, _) in &chapters {
                if let Some(running) = tracked.jobs.remove(&chapter_id) {
                    running.job.abort();
                }
                if tracked.states.remove(&chapter_id).is_some() {
                    removed.push(chapter_id);
                }
            }
            self.publish(&mut tracked, &[], removed, false);
        }
        let store = Arc::clone(&self.store);
        self.cleanup(move || {
            for (chapter_id, manga_id) in chapters {
                store.delete(manga_id, chapter_id);
            }
        });
    }

    pub fn delete_all(self: &Arc<Self>) {
        {
            let mut tracked = self.lock();
            for (_, running) in tracked.jobs.drain() {
                running.job.abort();
            }
            tracked.states.clear();
            self.publish(&mut tracked, &[], Vec::new(), true);
        }
        let store = Arc::clone(&self.store);
        self.cleanup(move || store.clear());
    }

    fn cleanup(self: &Arc<Self>, block: impl FnOnce() + Send + 'static) {
        self.cleanups.send_modify(|n| *n += 1);
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            if let Ok(_permit) = this.chapter_gate.acquire().await {
                let _ = blocking(block).await;
            }
            this.cleanups.send_modify(|n| *n -= 1);
        });
    }

    async fn run(&self, manga: &Manga, chapter: Chapter) {
        let mut cleanups = self.cleanups.subscribe();
        let _ = cleanups.wait_for(|n| *n == 0).await;
        let Ok(_permit) = self.chapter_gate.acquire().await else {
            return;
        };
        self.save_cover(manga).await;
        match self.save_chapter(&manga.title, &chapter).await {
            Ok(()) => self.set_tracked(chapter.id, OfflineState::Downloaded),
            Err(err) => {
                tracing::warn!("Offline download failed for {}: {err}", chapter.id);
                {
                    let mut tracked = self.lock();
                    if tracked.states.remove(&chapter.id).is_some() {
                        self.publish(&mut tracked, &[], vec![chapter.id], false);
                    }
                }
                self.prune_if_orphaned(&chapter).await;
                self.toast_once(err.connection_error());
            }
        }
    }

    fn set_tracked(&self, chapter_id: i64, state: OfflineState) {
        let mut tracked = self.lock();
        let Some(entry) = tracked.states.get_mut(&chapter_id) else {
            return;
        };
        if entry.1 != state {
            entry.1 = state;
            self.publish(&mut tracked, &[chapter_id], Vec::new(), false);
        }
    }

    async fn save_chapter(&self, manga_title: &str, chapter: &Chapter) -> AppResult<()> {
        let urls = self.get_chapter_pages.as_flow(chapter.id).await?;
        if urls.is_empty() {
            return Err(AppError::NotFound(format!("pages for {}", chapter.name)));
        }
        self.blocking({
            let (manga_id, chapter_id) = (chapter.manga_id, chapter.id);
            move |store| {
                store.make_chapter_dir(manga_id, chapter_id)?;
                store.sweep_temp(manga_id, chapter_id);
                Ok(())
            }
        })
        .await?;
        let total = urls.len();
        let page_count = i32::try_from(total).unwrap_or(i32::MAX);
        let mut pages = stream::iter((0..page_count).zip(urls))
            .map(|(index, url)| self.fetch_page(chapter, index, url))
            .buffer_unordered(PAGE_WORKERS);
        let mut done = 0usize;
        while let Some(page) = pages.next().await {
            page?;
            done += 1;
            self.set_tracked(chapter.id, OfflineState::Downloading { progress: done as f32 / total as f32 });
        }
        let meta = OfflineChapterMeta { manga_title: manga_title.to_owned(), page_count, chapter: chapter.clone() };
        self.blocking(move |store| store.commit(&meta)).await
    }

    async fn save_cover(&self, manga: &Manga) {
        let manga_id = manga.id;
        if self.read(move |store| store.cover_path(manga_id).is_some()).await.unwrap_or(false) {
            return;
        }
        let Some(path) = manga.thumbnail_url.as_deref().filter(|p| !p.trim().is_empty()) else {
            return;
        };
        let saved = async {
            let response = self.http.send(&Call::get(path.trim_start_matches('/'))).await?;
            let bytes = read_bytes_capped(response, MAX_IMAGE_BYTES).await?;
            self.blocking(move |store| store.write_cover(manga_id, &bytes)).await
        }
        .await;
        if let Err(err) = saved {
            tracing::warn!("Offline cover not saved for {manga_id}: {err}");
        }
    }

    async fn prune_if_orphaned(&self, chapter: &Chapter) {
        let sibling_queued =
            self.lock().jobs.iter().any(|(&id, running)| id != chapter.id && running.manga_id == chapter.manga_id);
        if !sibling_queued {
            let manga_id = chapter.manga_id;
            let _ = self.read(move |store| store.delete_series_if_empty(manga_id)).await;
        }
    }

    async fn fetch_page(&self, chapter: &Chapter, index: i32, url: String) -> AppResult<()> {
        let (manga_id, chapter_id) = (chapter.manga_id, chapter.id);
        if self.read(move |store| store.has_page(manga_id, chapter_id, index)).await? {
            return Ok(());
        }
        if let Some(file) = (self.cached_page)(&url) {
            let cached = blocking(move || std::fs::read(file)).await?;
            if let Some(bytes) = cached.ok().filter(|bytes| !bytes.is_empty()) {
                return self.blocking(move |store| store.write_page(manga_id, chapter_id, index, &bytes)).await;
            }
        }
        let mut failures = 0;
        loop {
            let response = self.http.send(&Call::get(url.trim_start_matches('/'))).await?;
            match read_bytes_capped(response, MAX_IMAGE_BYTES).await {
                Ok(bytes) => return self.blocking(move |store| store.write_page(manga_id, chapter_id, index, &bytes)).await,
                Err(err) if !matches!(err, AppError::TooLarge(_)) => {
                    let Some(wait) = OFFLINE_PAGE_RETRY.retry(failures) else {
                        return Err(err);
                    };
                    tokio::time::sleep(wait).await;
                    failures += 1;
                }
                Err(err) => return Err(err),
            }
        }
    }

    async fn blocking(&self, work: impl FnOnce(&OfflineChapterStore) -> AppResult<()> + Send + 'static) -> AppResult<()> {
        let store = Arc::clone(&self.store);
        blocking_result(move || work(&store)).await
    }

    pub async fn read<T: Send + 'static>(&self, work: impl FnOnce(&OfflineChapterStore) -> T + Send + 'static) -> AppResult<T> {
        let store = Arc::clone(&self.store);
        blocking(move || work(&store)).await
    }

    fn toast_once(&self, connection: Option<ConnectionError>) {
        let mut last = self.last_toast.lock().unwrap_or_else(PoisonError::into_inner);
        if last.is_some_and(|(previous, at)| previous == connection && at.elapsed() < TOAST_WINDOW) {
            return;
        }
        *last = Some((connection, Instant::now()));
        self.events.publish(OfflineFailure { connection });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn state(chapter_id: i64, progress: Option<f32>) -> OfflineChapterState {
        let state = progress.map_or(OfflineState::Downloaded, |progress| OfflineState::Downloading { progress });
        OfflineChapterState { chapter_id, manga_id: 1, state }
    }

    fn change(revision: u64, changed: Vec<OfflineChapterState>, removed: Vec<i64>) -> OfflineStatesChanged {
        OfflineStatesChanged { revision, cleared: false, changed, removed }
    }

    #[test]
    fn merged_changes_keep_each_chapter_once_with_its_last_state() {
        let mut merged = change(1, vec![state(1, Some(0.1)), state(2, Some(0.5))], vec![3]);
        merged.merge(change(2, vec![state(1, Some(0.6)), state(3, None)], vec![2]));
        assert_eq!(merged, change(2, vec![state(1, Some(0.6)), state(3, None)], vec![2]));
        merged.merge(OfflineStatesChanged { revision: 3, cleared: true, changed: vec![state(4, None)], removed: Vec::new() });
        assert_eq!(merged, OfflineStatesChanged { revision: 3, cleared: true, changed: vec![state(4, None)], removed: Vec::new() });
        merged.merge(change(4, Vec::new(), vec![4]));
        assert!(merged.cleared && merged.changed.is_empty() && merged.removed == vec![4] && merged.revision == 4);
    }
}
