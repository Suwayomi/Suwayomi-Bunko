use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct RemoveMangaFromLibrary {
    library_repository: Arc<dyn LibraryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl RemoveMangaFromLibrary {
    pub fn new(library_repository: Arc<dyn LibraryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { library_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_ids: &[i64]) -> AppResult<()> {
        logged(self.as_flow(manga_ids), || format!("Failed to remove {manga_ids:?} from library")).await
    }

    pub fn as_flow<'a>(&'a self, manga_ids: &'a [i64]) -> Flow<'a, ()> {
        Box::pin(async move {
            if manga_ids.is_empty() {
                return Ok(());
            }
            self.library_repository.remove_manga_from_library(manga_ids.to_vec()).await?;
            self.server_listeners.update_manga(manga_ids.iter().copied());
            Ok(())
        })
    }
}
