use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, PoisonError};

use futures_util::TryStreamExt;
use serde::Serialize;

use crate::core::flow::StreamFlow;
use crate::domain::base::server_subscription::{ServerSubscription, ServiceStatus};
use crate::error::AppError;
use crate::domain::download::model::download_chapter::DownloadQueueItem;
use crate::domain::download::model::download_update::DownloadUpdateType;
use crate::domain::download::model::download_updates::DownloadUpdates;
use crate::domain::download::model::downloader_status::DownloaderState;
use crate::domain::download::service::download_repository::DownloadRepository;
use crate::events::Hub;

#[derive(Debug, Clone, PartialEq, Default, Serialize, specta::Type)]
pub struct DownloadServiceState {
    pub revision: u64,
    pub status: ServiceStatus,
    pub downloader_status: DownloaderState,
    pub download_queue: Vec<DownloadQueueItem>,
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type)]
#[serde(tag = "kind")]
pub enum QueueChange {
    Same,
    Items { items: Vec<DownloadQueueItem> },
    Whole { queue: Vec<DownloadQueueItem> },
}

impl QueueChange {
    pub fn merge(&mut self, next: Self) {
        match (self, next) {
            (_, Self::Same) => {}
            (Self::Items { items }, Self::Items { items: next }) => {
                for item in next {
                    match items.iter_mut().find(|it| it.chapter.id == item.chapter.id) {
                        Some(slot) => *slot = item,
                        None => items.push(item),
                    }
                }
            }
            (Self::Whole { queue }, Self::Items { items: next }) => {
                for item in next {
                    if let Some(slot) = queue.iter_mut().find(|it| it.chapter.id == item.chapter.id) {
                        *slot = item;
                    }
                }
            }
            (current, next) => *current = next,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, specta::Type, tauri_specta::Event)]
pub struct DownloadServiceChanged {
    pub revision: u64,
    pub status: ServiceStatus,
    pub downloader_status: DownloaderState,
    pub queue: QueueChange,
}

#[derive(Debug, Default, PartialEq)]
struct Touched {
    whole: bool,
    items: Vec<i64>,
}

impl Touched {
    fn item(&mut self, id: i64) {
        if !self.items.contains(&id) {
            self.items.push(id);
        }
    }
}

impl DownloadServiceState {
    fn update(&mut self, change: impl FnOnce(&mut Self) -> Touched) -> Option<DownloadServiceChanged> {
        let (status, downloader_status) = (self.status, self.downloader_status);
        let touched = change(self);
        let queue = self.change(touched);
        if queue == QueueChange::Same && status == self.status && downloader_status == self.downloader_status {
            return None;
        }
        self.revision += 1;
        Some(DownloadServiceChanged { revision: self.revision, status: self.status, downloader_status: self.downloader_status, queue })
    }

    fn forget(&mut self) -> Touched {
        *self = Self { revision: self.revision, ..Self::default() };
        Touched { whole: true, items: Vec::new() }
    }

    fn set_status(&mut self, status: ServiceStatus) -> Touched {
        self.status = status;
        Touched::default()
    }

    fn apply(&mut self, updates: DownloadUpdates) -> Touched {
        let mut touched = Touched::default();
        if let Some(initial) = updates.initial {
            self.download_queue = initial;
            touched.whole = true;
        }
        self.downloader_status = updates.state;
        for update in updates.updates.unwrap_or_default() {
            let (Some(kind), download) = (update.r#type, update.download) else { continue };
            let queue = &mut self.download_queue;
            match (kind, download) {
                (DownloadUpdateType::Paused | DownloadUpdateType::Stopped, _) => self.downloader_status = DownloaderState::Stopped,
                (DownloadUpdateType::Queued, Some(download)) => {
                    queue.retain(|item| item.chapter.id != download.chapter.id);
                    let at = clamp_position(download.position, queue.len());
                    queue.insert(at, download);
                    touched.whole = true;
                }
                (DownloadUpdateType::Dequeued | DownloadUpdateType::Finished, Some(download)) => {
                    let before = queue.len();
                    queue.retain(|item| item.chapter.id != download.chapter.id);
                    touched.whole |= queue.len() != before;
                }
                (DownloadUpdateType::Error, Some(download)) => {
                    if let Some(item) = queue.iter_mut().find(|item| item.chapter.id == download.chapter.id) {
                        if item.state != download.state {
                            item.state = download.state;
                            touched.item(item.chapter.id);
                        }
                    }
                }
                (DownloadUpdateType::Progress, Some(download)) => {
                    if let Some(item) = queue.iter_mut().find(|item| item.chapter.id == download.chapter.id) {
                        if item.progress != download.progress || item.state != download.state || item.chapter != download.chapter {
                            item.progress = download.progress;
                            item.state = download.state;
                            item.chapter = download.chapter;
                            touched.item(item.chapter.id);
                        }
                    }
                }
                (DownloadUpdateType::Position, Some(download)) => {
                    if let Some(index) = queue.iter().position(|item| item.chapter.id == download.chapter.id) {
                        queue.remove(index);
                        let at = clamp_position(download.position, queue.len());
                        queue.insert(at, download);
                        touched.whole = true;
                    }
                }
                (_, None) => {}
            }
        }
        touched
    }

    fn change(&self, touched: Touched) -> QueueChange {
        if touched.whole {
            return QueueChange::Whole { queue: self.download_queue.clone() };
        }
        if touched.items.is_empty() {
            return QueueChange::Same;
        }
        let items = self.download_queue.iter().filter(|item| touched.items.contains(&item.chapter.id)).cloned().collect();
        QueueChange::Items { items }
    }
}

fn clamp_position(position: i32, len: usize) -> usize {
    usize::try_from(position).unwrap_or(0).min(len)
}

pub struct DownloadService {
    download_repository: Arc<dyn DownloadRepository>,
    events: Arc<Hub>,
    state: Mutex<DownloadServiceState>,
    server: AtomicU64,
}

impl DownloadService {
    pub fn new(download_repository: Arc<dyn DownloadRepository>, events: Arc<Hub>) -> Self {
        Self { download_repository, events, state: Mutex::new(DownloadServiceState::default()), server: AtomicU64::new(0) }
    }

    pub fn state(&self) -> DownloadServiceState {
        self.state.lock().unwrap_or_else(PoisonError::into_inner).clone()
    }

    pub fn forget_server(&self) {
        self.update(|state| {
            self.server.fetch_add(1, Ordering::Relaxed);
            state.forget()
        });
    }

    fn update(&self, change: impl FnOnce(&mut DownloadServiceState) -> Touched) {
        let mut state = self.state.lock().unwrap_or_else(PoisonError::into_inner);
        if let Some(changed) = state.update(change) {
            self.events.publish(changed);
        }
    }

    fn update_from(&self, server: u64, change: impl FnOnce(&mut DownloadServiceState) -> Touched) {
        self.update(|state| if self.server.load(Ordering::Relaxed) == server { change(state) } else { Touched::default() });
    }

    async fn fetch_download_status(&self, server: u64) {
        match self.download_repository.download_status().await {
            Ok(status) => self.update_from(server, |state| {
                state.status = ServiceStatus::Running;
                state.download_queue = status.queue;
                state.downloader_status = status.status;
                Touched { whole: true, items: Vec::new() }
            }),
            Err(err) => tracing::warn!("Could not fetch the download status: {err}"),
        }
    }
}

impl ServerSubscription for DownloadService {
    const NAME: &'static str = "download status";
    type Update = (u64, DownloadUpdates);

    fn subscription(&self) -> StreamFlow<'_, Self::Update> {
        let server = self.server.load(Ordering::Relaxed);
        Box::pin(self.download_repository.download_subscription().map_ok(move |updates| (server, updates)))
    }

    fn connecting(&self, stalled: bool, _failure: Option<&AppError>) {
        self.update(|state| state.set_status(if stalled { ServiceStatus::Stopped } else { ServiceStatus::Starting }));
    }

    async fn receive(&self, (server, updates): Self::Update) {
        if updates.omitted_updates {
            self.update_from(server, |state| state.set_status(ServiceStatus::Running));
            tracing::info!("Omitted updates detected, fetching fresh download status");
            self.fetch_download_status(server).await;
            return;
        }
        self.update_from(server, |state| {
            state.status = ServiceStatus::Running;
            state.apply(updates)
        });
    }
}

#[cfg(test)]
mod tests {
    use std::collections::VecDeque;

    use futures_util::{stream, StreamExt};
    use tokio::sync::Notify;

    use super::*;
    use crate::core::flow::Flow;
    use crate::domain::download::model::download_chapter::{DownloadChapter, DownloadManga};
    use crate::domain::download::model::download_state::DownloadState;
    use crate::domain::download::model::download_status::DownloadStatus;
    use crate::domain::download::model::download_update::DownloadUpdate;

    struct Scripted {
        subscriptions: Mutex<VecDeque<Vec<DownloadUpdates>>>,
        answers: Notify,
    }

    impl DownloadRepository for Scripted {
        fn start_downloading(&self) -> Flow<'_, ()> {
            unreachable!()
        }
        fn stop_downloading(&self) -> Flow<'_, ()> {
            unreachable!()
        }
        fn clear_download_queue(&self) -> Flow<'_, ()> {
            unreachable!()
        }
        fn queue_chapter_download(&self, _: i64) -> Flow<'_, ()> {
            unreachable!()
        }
        fn stop_chapter_download(&self, _: i64) -> Flow<'_, ()> {
            unreachable!()
        }
        fn reorder_chapter_download(&self, _: i64, _: i32) -> Flow<'_, ()> {
            unreachable!()
        }
        fn batch_download(&self, _: Vec<i64>) -> Flow<'_, ()> {
            unreachable!()
        }
        fn download_subscription(&self) -> StreamFlow<'_, DownloadUpdates> {
            let updates = self.subscriptions.lock().unwrap().pop_front().unwrap();
            Box::pin(stream::iter(updates.into_iter().map(Ok)))
        }
        fn download_status(&self) -> Flow<'_, DownloadStatus> {
            Box::pin(async {
                self.answers.notified().await;
                Ok(DownloadStatus { status: DownloaderState::Started, queue: vec![item(1, 0), item(2, 1)] })
            })
        }
    }

    fn scripted<const N: usize>(subscriptions: [Vec<DownloadUpdates>; N]) -> (Arc<Scripted>, DownloadService) {
        let server = Arc::new(Scripted { subscriptions: Mutex::new(subscriptions.into()), answers: Notify::new() });
        (Arc::clone(&server), DownloadService::new(server, Arc::new(Hub::default())))
    }

    async fn next<T>(subscription: &mut StreamFlow<'_, T>) -> T {
        subscription.next().await.unwrap().unwrap()
    }

    fn initial(queue: &[i64]) -> DownloadUpdates {
        DownloadUpdates {
            initial: Some(queue.iter().zip(0..).map(|(id, position)| item(*id, position)).collect()),
            omitted_updates: false,
            state: DownloaderState::Started,
            updates: None,
        }
    }

    fn item(id: i64, position: i32) -> DownloadQueueItem {
        DownloadQueueItem {
            position,
            progress: 0.0,
            state: DownloadState::Queued,
            tries: 0,
            chapter: DownloadChapter { id, name: format!("Chapter {id}"), page_count: 0 },
            manga: DownloadManga { id: 1, title: "Title".to_owned(), thumbnail_url: None, thumbnail_url_last_fetched: 0 },
        }
    }

    fn updates(state: DownloaderState, list: Vec<(DownloadUpdateType, DownloadQueueItem)>) -> DownloadUpdates {
        DownloadUpdates {
            initial: None,
            omitted_updates: false,
            state,
            updates: Some(list.into_iter().map(|(t, d)| DownloadUpdate { r#type: Some(t), download: Some(d) }).collect()),
        }
    }

    fn ids(state: &DownloadServiceState) -> Vec<i64> {
        state.download_queue.iter().map(|i| i.chapter.id).collect()
    }

    #[test]
    fn initial_replaces_the_queue_and_updates_patch_it_like_android() {
        let mut state = DownloadServiceState::default();
        state.apply(DownloadUpdates {
            initial: Some(vec![item(1, 0), item(2, 1), item(3, 2)]),
            omitted_updates: false,
            state: DownloaderState::Started,
            updates: None,
        });
        assert_eq!(ids(&state), vec![1, 2, 3]);
        assert_eq!(state.downloader_status, DownloaderState::Started);

        let mut progress = item(1, 0);
        progress.progress = 0.5;
        progress.state = DownloadState::Downloading;
        progress.chapter.page_count = 20;
        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Progress, progress)]));
        assert_eq!(state.download_queue[0].progress, 0.5);
        assert_eq!(state.download_queue[0].chapter.page_count, 20);

        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Position, item(3, 0))]));
        assert_eq!(ids(&state), vec![3, 1, 2]);
        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Position, item(9, 0))]));
        assert_eq!(ids(&state), vec![3, 1, 2]);

        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Queued, item(4, 99))]));
        assert_eq!(ids(&state), vec![3, 1, 2, 4]);
        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Queued, item(2, 0))]));
        assert_eq!(ids(&state), vec![2, 3, 1, 4]);

        state.apply(updates(
            DownloaderState::Started,
            vec![(DownloadUpdateType::Finished, item(3, 0)), (DownloadUpdateType::Dequeued, item(4, 0))],
        ));
        assert_eq!(ids(&state), vec![2, 1]);

        let mut failed = item(1, 1);
        failed.state = DownloadState::Error;
        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Error, failed)]));
        assert_eq!(state.download_queue[1].state, DownloadState::Error);

        state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Paused, item(2, 0))]));
        assert_eq!(state.downloader_status, DownloaderState::Stopped);
    }

    #[test]
    fn progress_touches_items_and_reorders_touch_the_queue() {
        let mut state = DownloadServiceState::default();
        let whole = state.apply(DownloadUpdates {
            initial: Some(vec![item(1, 0), item(2, 1)]),
            omitted_updates: false,
            state: DownloaderState::Started,
            updates: None,
        });
        assert!(whole.whole);
        let mut progress = item(2, 1);
        progress.progress = 0.25;
        let touched = state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Progress, progress.clone())]));
        assert_eq!(touched, Touched { whole: false, items: vec![2] });
        assert_eq!(state.change(touched), QueueChange::Items { items: vec![progress.clone()] });
        let same = state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Progress, progress)]));
        assert_eq!(state.change(same), QueueChange::Same);
        let gone = state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Finished, item(9, 0))]));
        assert_eq!(gone, Touched::default());
        let moved = state.apply(updates(DownloaderState::Started, vec![(DownloadUpdateType::Position, item(2, 0))]));
        assert!(moved.whole);
    }

    #[test]
    fn a_forgotten_queue_is_published_whole_and_empty() {
        let mut state = DownloadServiceState {
            revision: 7,
            status: ServiceStatus::Running,
            downloader_status: DownloaderState::Started,
            download_queue: vec![item(1, 0), item(2, 1)],
        };
        let changed = DownloadServiceChanged {
            revision: 8,
            status: ServiceStatus::Starting,
            downloader_status: DownloaderState::Stopped,
            queue: QueueChange::Whole { queue: Vec::new() },
        };
        assert_eq!(state.update(DownloadServiceState::forget), Some(changed));
    }

    #[tokio::test]
    async fn after_a_switch_only_the_new_server_fills_the_queue() {
        let (_, service) = scripted([vec![initial(&[1, 2]), initial(&[1, 2, 3])], vec![initial(&[7])]]);
        let mut old = service.subscription();
        service.receive(next(&mut old).await).await;
        assert_eq!(ids(&service.state()), [1, 2]);
        let late = next(&mut old).await;

        service.forget_server();
        let forgotten = DownloadServiceState { revision: 2, ..DownloadServiceState::default() };
        assert_eq!(service.state(), forgotten);
        service.receive(late).await;
        assert_eq!(service.state(), forgotten);

        let mut new = service.subscription();
        service.receive(next(&mut new).await).await;
        assert_eq!(ids(&service.state()), [7]);
    }

    #[tokio::test]
    async fn a_queue_the_old_server_was_still_asked_for_is_dropped() {
        let (server, service) = scripted([vec![DownloadUpdates { omitted_updates: true, ..initial(&[]) }]]);
        let omitted = next(&mut service.subscription()).await;
        tokio::join!(service.receive(omitted), async {
            assert_eq!(service.state().status, ServiceStatus::Running);
            service.forget_server();
            server.answers.notify_one();
        });
        assert_eq!(service.state(), DownloadServiceState { revision: 2, ..DownloadServiceState::default() });
    }

    #[test]
    fn queue_changes_merge_into_the_newest_values() {
        let mut first = item(1, 0);
        first.progress = 0.1;
        let mut later = item(1, 0);
        later.progress = 0.2;
        let mut change = QueueChange::Items { items: vec![first, item(2, 1)] };
        change.merge(QueueChange::Items { items: vec![later.clone()] });
        change.merge(QueueChange::Same);
        assert_eq!(change, QueueChange::Items { items: vec![later.clone(), item(2, 1)] });

        let mut whole = QueueChange::Whole { queue: vec![item(1, 0), item(3, 1)] };
        whole.merge(QueueChange::Items { items: vec![later.clone(), item(4, 2)] });
        assert_eq!(whole, QueueChange::Whole { queue: vec![later, item(3, 1)] });
        whole.merge(QueueChange::Whole { queue: Vec::new() });
        assert_eq!(whole, QueueChange::Whole { queue: Vec::new() });

        let mut same = QueueChange::Same;
        same.merge(QueueChange::Items { items: vec![item(5, 0)] });
        assert_eq!(same, QueueChange::Items { items: vec![item(5, 0)] });
    }
}
