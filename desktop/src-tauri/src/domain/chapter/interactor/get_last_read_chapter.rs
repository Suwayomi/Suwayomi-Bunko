use std::sync::Arc;

use crate::core::flow::Flow;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::updates::model::manga_and_chapter::MangaAndChapter;

pub struct GetLastReadChapter {
    chapter_repository: Arc<dyn ChapterRepository>,
}

impl GetLastReadChapter {
    pub fn new(chapter_repository: Arc<dyn ChapterRepository>) -> Self {
        Self { chapter_repository }
    }

    pub fn as_flow(&self) -> Flow<'_, Option<MangaAndChapter>> {
        Box::pin(async move {
            Ok(self.chapter_repository.get_last_read().await.unwrap_or_else(|err| {
                tracing::warn!("Failed to get the last read chapter: {err}");
                None
            }))
        })
    }
}
