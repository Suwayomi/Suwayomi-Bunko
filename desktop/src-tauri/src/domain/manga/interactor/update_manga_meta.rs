use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::core::url_component::decode_url_query_component;
use crate::domain::manga::model::manga::Manga;
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;
use crate::domain::base::meta_key::MetaKey;

pub struct UpdateMangaMeta {
    manga_repository: Arc<dyn MangaRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl UpdateMangaMeta {
    pub fn new(manga_repository: Arc<dyn MangaRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { manga_repository, server_listeners }
    }

    pub async fn r#await(&self, manga: &Manga, reader_mode: String) -> AppResult<()> {
        let message = || format!("Failed to update {}({}) meta", manga.title, manga.id);
        logged(self.as_flow(manga, reader_mode), message).await
    }

    pub fn as_flow<'a>(&'a self, manga: &'a Manga, reader_mode: String) -> Flow<'a, ()> {
        Box::pin(async move {
            if reader_mode != decode_url_query_component(&manga.meta.bunko_reader_mode) {
                self.manga_repository.update_manga_meta(manga.id, MetaKey::ReaderMode, reader_mode).await?;
                self.server_listeners.update_manga([manga.id]);
            }
            Ok(())
        })
    }
}
