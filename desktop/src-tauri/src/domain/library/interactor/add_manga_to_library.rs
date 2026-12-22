use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct AddMangaToLibrary {
    library_repository: Arc<dyn LibraryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl AddMangaToLibrary {
    pub fn new(library_repository: Arc<dyn LibraryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { library_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_id: i64) -> AppResult<()> {
        logged(self.as_flow(manga_id), || format!("Failed to add {manga_id} to library")).await
    }

    pub fn as_flow(&self, manga_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            self.library_repository.add_manga_to_library(manga_id).await?;
            self.server_listeners.update_manga([manga_id]);
            Ok(())
        })
    }
}
