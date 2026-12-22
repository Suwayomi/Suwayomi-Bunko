use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::manga::model::manga::Manga;
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct RefreshManga {
    manga_repository: Arc<dyn MangaRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl RefreshManga {
    pub fn new(manga_repository: Arc<dyn MangaRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { manga_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_id: i64) -> AppResult<Manga> {
        logged(self.as_flow(manga_id), || format!("Failed to refresh manga {manga_id}")).await
    }

    pub fn as_flow(&self, manga_id: i64) -> Flow<'_, Manga> {
        Box::pin(async move {
            let manga = self.manga_repository.refresh_manga(manga_id).await?;
            self.server_listeners.update_manga([manga_id]);
            Ok(manga)
        })
    }
}
