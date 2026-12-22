use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;
use crate::domain::base::meta_key::MetaKey;

pub struct UpdateChapterMeta {
    chapter_repository: Arc<dyn ChapterRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl UpdateChapterMeta {
    pub fn new(chapter_repository: Arc<dyn ChapterRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { chapter_repository, server_listeners }
    }

    pub async fn r#await(&self, chapter_id: i64, manga_id: i64, page_offset: i32) -> AppResult<()> {
        let message = || format!("Failed to update page offset of chapter {chapter_id}");
        logged(self.as_flow(chapter_id, manga_id, page_offset), message).await
    }

    pub fn as_flow(&self, chapter_id: i64, manga_id: i64, page_offset: i32) -> Flow<'_, ()> {
        Box::pin(async move {
            self.chapter_repository.update_chapter_meta(chapter_id, MetaKey::PageOffset, page_offset.to_string()).await?;
            self.server_listeners.update_manga([manga_id]);
            Ok(())
        })
    }
}
