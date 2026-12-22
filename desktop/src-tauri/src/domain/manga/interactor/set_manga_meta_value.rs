use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;
use crate::domain::base::meta_key::MetaKey;

pub struct SetMangaMetaValue {
    manga_repository: Arc<dyn MangaRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl SetMangaMetaValue {
    pub fn new(manga_repository: Arc<dyn MangaRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { manga_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_id: i64, key: MetaKey, value: Option<String>) -> AppResult<()> {
        logged(self.as_flow(manga_id, key, value), || format!("Failed to save {} of {manga_id}", key.as_str())).await
    }

    pub fn as_flow(&self, manga_id: i64, key: MetaKey, value: Option<String>) -> Flow<'_, ()> {
        Box::pin(async move {
            match value {
                None => self.manga_repository.delete_manga_meta(manga_id, key).await?,
                Some(value) => self.manga_repository.update_manga_meta(manga_id, key, value).await?,
            }
            self.server_listeners.update_manga([manga_id]);
            Ok(())
        })
    }
}
