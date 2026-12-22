use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct DeleteChapterDownload {
    chapter_repository: Arc<dyn ChapterRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl DeleteChapterDownload {
    pub fn new(chapter_repository: Arc<dyn ChapterRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { chapter_repository, server_listeners }
    }

    pub async fn r#await(&self, chapter_ids: &[i64], manga_ids: &[i64]) -> AppResult<()> {
        logged(self.as_flow(chapter_ids, manga_ids), || format!("Failed to delete chapter download for {chapter_ids:?}")).await
    }

    pub fn as_flow<'a>(&'a self, chapter_ids: &'a [i64], manga_ids: &'a [i64]) -> Flow<'a, ()> {
        Box::pin(async move {
            match chapter_ids {
                [] => return Ok(()),
                [chapter_id] => self.chapter_repository.delete_downloaded_chapter(*chapter_id).await?,
                _ => self.chapter_repository.delete_downloaded_chapters(chapter_ids.to_vec()).await?,
            }
            self.server_listeners.update_manga(manga_ids.iter().copied());
            Ok(())
        })
    }
}
