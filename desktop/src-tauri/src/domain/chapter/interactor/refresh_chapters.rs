use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct RefreshChapters {
    chapter_repository: Arc<dyn ChapterRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl RefreshChapters {
    pub fn new(chapter_repository: Arc<dyn ChapterRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { chapter_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_id: i64) -> AppResult<Vec<Chapter>> {
        logged(self.as_flow(manga_id), || format!("Failed to refresh chapters for {manga_id}")).await
    }

    pub fn as_flow(&self, manga_id: i64) -> Flow<'_, Vec<Chapter>> {
        Box::pin(async move {
            let chapters = self.chapter_repository.fetch_chapters(manga_id).await?;
            self.server_listeners.update_manga([manga_id]);
            Ok(chapters)
        })
    }
}
