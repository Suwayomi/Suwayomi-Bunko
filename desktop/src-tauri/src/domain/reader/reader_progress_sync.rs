use std::collections::BTreeMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, PoisonError};

use serde::Serialize;
use tokio::sync::{mpsc, watch, Notify};

use super::chapter_progress::{with_progress, ChapterProgress};
use super::pending_progress_store::{PendingProgressStore, PendingQueue};
use crate::core::blocking::blocking;
use crate::core::cadence::{PROGRESS_RETRY, PROGRESS_SAVE_GAP, PROGRESS_SAVE_LATEST};
use crate::core::once::StartOnce;
use crate::domain::chapter::interactor::update_chapter::UpdateChapter;
use crate::domain::chapter::interactor::update_chapter_meta::UpdateChapterMeta;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::service::chapter_repository::ChapterPatch;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::ui::service::ui_preferences::UiPreferences;
use crate::error::{AppError, AppResult};
use crate::events::Hub;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, specta::Type, tauri_specta::Event)]
pub struct SyncStatus {
    pub queued: u32,
    pub offline: bool,
    pub auth_needed: bool,
}

pub struct ReaderProgressSync {
    update_chapter: Arc<UpdateChapter>,
    update_chapter_meta: Arc<UpdateChapterMeta>,
    ui_preferences: Arc<UiPreferences>,
    events: Arc<Hub>,
    store: Arc<PendingProgressStore>,
    pending: Mutex<PendingQueue>,
    save_wake: Notify,
    unreachable: AtomicBool,
    auth_needed: AtomicBool,
    wake: mpsc::Sender<()>,
    network_back: mpsc::Sender<()>,
    receivers: StartOnce<(mpsc::Receiver<()>, mpsc::Receiver<()>)>,
}

impl ReaderProgressSync {
    pub fn new(
        update_chapter: Arc<UpdateChapter>,
        update_chapter_meta: Arc<UpdateChapterMeta>,
        ui_preferences: Arc<UiPreferences>,
        events: Arc<Hub>,
        store: PendingProgressStore,
    ) -> Self {
        let (wake, wake_rx) = mpsc::channel(1);
        let (network_back, network_rx) = mpsc::channel(1);
        Self {
            update_chapter,
            update_chapter_meta,
            ui_preferences,
            events,
            store: Arc::new(store),
            pending: Mutex::new(BTreeMap::new()),
            save_wake: Notify::new(),
            unreachable: AtomicBool::new(false),
            auth_needed: AtomicBool::new(false),
            wake,
            network_back,
            receivers: StartOnce::new((wake_rx, network_rx)),
        }
    }

    pub fn start(self: &Arc<Self>, mut offline: watch::Receiver<bool>) {
        let Some((mut wake, mut network_back)) = self.receivers.claim() else {
            return;
        };
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            let store = Arc::clone(&this.store);
            let loaded = blocking(move || store.load()).await.unwrap_or_default();
            {
                let mut queue = this.lock();
                for (id, progress) in loaded {
                    queue.entry(id).or_insert(progress);
                }
            }
            this.save_wake.notify_one();
            this.publish();
            let _ = this.wake.try_send(());
            while wake.recv().await.is_some() {
                this.drain(&mut network_back).await;
            }
        });
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            loop {
                this.save_wake.notified().await;
                let latest = tokio::time::Instant::now() + PROGRESS_SAVE_LATEST;
                loop {
                    let quiet = PROGRESS_SAVE_GAP.min(latest.saturating_duration_since(tokio::time::Instant::now()));
                    if quiet.is_zero() || tokio::time::timeout(quiet, this.save_wake.notified()).await.is_err() {
                        break;
                    }
                }
                let saver = Arc::clone(&this);
                let _ = blocking(move || saver.flush()).await;
            }
        });
        let back = self.network_back.clone();
        tauri::async_runtime::spawn(async move {
            let mut was_offline = *offline.borrow();
            while offline.changed().await.is_ok() {
                let now_offline = *offline.borrow();
                if was_offline && !now_offline {
                    let _ = back.try_send(());
                }
                was_offline = now_offline;
            }
        });
    }

    pub fn status(&self) -> SyncStatus {
        let queued = u32::try_from(self.lock().len()).unwrap_or(u32::MAX);
        let auth = self.auth_needed.load(Ordering::Relaxed);
        SyncStatus {
            queued,
            offline: self.unreachable.load(Ordering::Relaxed) && !auth && queued > 0,
            auth_needed: auth && queued > 0,
        }
    }

    pub fn queued(&self) -> Vec<ChapterProgress> {
        self.lock().values().cloned().collect()
    }

    pub fn with_pending(&self, chapters: Vec<Chapter>) -> Vec<Chapter> {
        let queue = self.lock();
        chapters.into_iter().map(|c| {
            let progress = queue.get(&c.id);
            with_progress(c, progress)
        }).collect()
    }

    pub fn mark_read(&self, chapter_id: i64, manga_id: i64) {
        self.submit(chapter_id, manga_id, |p| p.read = Some(true));
    }

    pub fn last_page_read(&self, chapter_id: i64, manga_id: i64, page: i32) {
        self.submit(chapter_id, manga_id, |p| p.last_page_read = Some(page));
    }

    pub fn page_offset(&self, chapter_id: i64, manga_id: i64, offset: i32) {
        self.submit(chapter_id, manga_id, |p| p.page_offset = Some(offset));
    }

    pub fn credentials_changed(&self) {
        if self.auth_needed.swap(false, Ordering::Relaxed) {
            let _ = self.wake.try_send(());
        }
    }

    fn submit(&self, chapter_id: i64, manga_id: i64, change: impl FnOnce(&mut ChapterProgress)) {
        if self.ui_preferences.incognito() {
            return;
        }
        let changed = self.change(|queue| {
            let entry = queue.entry(chapter_id).or_insert_with(|| ChapterProgress::new(chapter_id, manga_id));
            let before = entry.clone();
            change(entry);
            *entry != before
        });
        if changed {
            let _ = self.wake.try_send(());
        }
    }

    pub fn flush(&self) {
        if let Err(err) = self.store.save(|| self.lock().clone()) {
            tracing::warn!("Pending progress queue not saved: {err}");
        }
    }

    fn lock(&self) -> std::sync::MutexGuard<'_, PendingQueue> {
        self.pending.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn change(&self, change: impl FnOnce(&mut PendingQueue) -> bool) -> bool {
        if !change(&mut self.lock()) {
            return false;
        }
        self.save_wake.notify_one();
        self.publish();
        true
    }

    fn publish(&self) {
        self.events.publish(self.status());
    }

    async fn drain(&self, network_back: &mut mpsc::Receiver<()>) {
        let mut rounds = 0;
        loop {
            let snapshot: Vec<ChapterProgress> = self.lock().values().cloned().collect();
            if snapshot.is_empty() {
                return;
            }
            let _ = network_back.try_recv();
            let mut failures = Vec::new();
            for progress in snapshot {
                match self.send(&progress).await {
                    Ok(()) => self.settle(&progress),
                    Err(err @ AppError::Rejected(_)) => {
                        tracing::warn!("Server rejected progress for {}, dropping it: {err}", progress.chapter_id);
                        self.settle(&progress);
                    }
                    Err(err) => failures.push(err),
                }
            }
            let auth = failures.iter().any(|e| e.connection_error() == Some(ConnectionError::Unauthorized));
            self.auth_needed.store(auth, Ordering::Relaxed);
            if auth {
                tracing::warn!("Progress sync paused, server refused the credentials: {}", failures[0]);
                self.unreachable.store(false, Ordering::Relaxed);
                self.publish();
                return;
            }
            self.unreachable.store(!failures.is_empty(), Ordering::Relaxed);
            self.publish();
            let Some(first) = failures.first() else {
                rounds = 0;
                continue;
            };
            let wait = PROGRESS_RETRY.delay(rounds);
            tracing::warn!("Progress sync deferred for {} chapter(s), retrying in {wait:?}: {first}", failures.len());
            rounds = match tokio::time::timeout(wait, network_back.recv()).await {
                Ok(Some(())) => 0,
                _ => rounds.saturating_add(1),
            };
        }
    }

    fn settle(&self, sent: &ChapterProgress) {
        self.change(|queue| {
            if queue.get(&sent.chapter_id) == Some(sent) {
                queue.remove(&sent.chapter_id);
                true
            } else {
                false
            }
        });
    }

    async fn send(&self, progress: &ChapterProgress) -> AppResult<()> {
        if progress.read.is_some() || progress.last_page_read.is_some() {
            let patch = ChapterPatch { bookmarked: None, read: progress.read, last_page_read: progress.last_page_read };
            self.update_chapter.as_flow(progress.chapter_id, progress.manga_id, patch, true).await?;
        }
        if let Some(offset) = progress.page_offset {
            self.update_chapter_meta.as_flow(progress.chapter_id, progress.manga_id, offset).await?;
        }
        Ok(())
    }
}
