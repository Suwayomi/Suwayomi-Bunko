use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::chapter::service::chapter_repository::{ChapterPatch, ChapterRepository};
use crate::domain::download::interactor::auto_delete_downloads::{AutoDeleteDownloads, MarkedChapters};
use crate::domain::server_listeners::ServerListeners;
use crate::domain::track::interactor::sync_track_progress::SyncTrackProgress;
use crate::error::AppResult;

pub struct UpdateChapter {
    chapter_repository: Arc<dyn ChapterRepository>,
    server_listeners: Arc<ServerListeners>,
    auto_delete_downloads: Arc<AutoDeleteDownloads>,
    sync_track_progress: Arc<SyncTrackProgress>,
}

impl UpdateChapter {
    pub fn new(
        chapter_repository: Arc<dyn ChapterRepository>,
        server_listeners: Arc<ServerListeners>,
        auto_delete_downloads: Arc<AutoDeleteDownloads>,
        sync_track_progress: Arc<SyncTrackProgress>,
    ) -> Self {
        Self { chapter_repository, server_listeners, auto_delete_downloads, sync_track_progress }
    }

    pub async fn r#await(&self, chapter_ids: &[i64], manga_ids: &[i64], patch: ChapterPatch) -> AppResult<()> {
        logged(self.mark_by_hand(chapter_ids, manga_ids, patch), || format!("Failed to update chapters {chapter_ids:?}")).await
    }

    pub fn as_flow(&self, chapter_id: i64, manga_id: i64, patch: ChapterPatch, from_reader: bool) -> Flow<'_, ()> {
        Box::pin(async move {
            let unread_before = if patch.read == Some(true) && !from_reader {
                self.auto_delete_downloads.unread_before_marking(&[manga_id], &[chapter_id]).await
            } else {
                MarkedChapters::default()
            };
            let read = patch.read;
            let tracked = self.chapter_repository.update_chapter(chapter_id, patch).await?;
            self.on_stored(&[manga_id], &tracked, read, || {
                if from_reader {
                    self.auto_delete_downloads.on_reader_read(manga_id, chapter_id);
                } else {
                    self.auto_delete_downloads.on_marked_read(unread_before);
                }
            });
            Ok(())
        })
    }

    fn mark_by_hand<'a>(&'a self, chapter_ids: &'a [i64], manga_ids: &'a [i64], patch: ChapterPatch) -> Flow<'a, ()> {
        Box::pin(async move {
            if chapter_ids.is_empty() {
                return Ok(());
            }
            let unread = if patch.read == Some(true) {
                self.auto_delete_downloads.unread_before_marking(manga_ids, chapter_ids).await
            } else {
                MarkedChapters::default()
            };
            let read = patch.read;
            let tracked = self.chapter_repository.update_chapters(chapter_ids.to_vec(), patch).await?;
            self.on_stored(manga_ids, &tracked, read, || self.auto_delete_downloads.on_marked_read(unread));
            Ok(())
        })
    }

    fn on_stored(&self, manga_ids: &[i64], tracked: &[i64], read: Option<bool>, on_read: impl FnOnce()) {
        self.server_listeners.update_manga(manga_ids.iter().copied());
        if read == Some(true) {
            self.sync_track_progress.request(tracked);
            on_read();
        }
    }
}
