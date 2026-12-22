use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::model::category::Category;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct UpdateMangasCategories {
    category_repository: Arc<dyn CategoryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl UpdateMangasCategories {
    pub fn new(category_repository: Arc<dyn CategoryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { category_repository, server_listeners }
    }

    pub async fn r#await(&self, manga_ids: &[i64], add: &[i64], remove: &[i64]) -> AppResult<()> {
        logged(self.as_flow(manga_ids, add, remove), || format!("Failed to change the categories of {manga_ids:?}")).await
    }

    pub fn as_flow<'a>(&'a self, manga_ids: &[i64], add: &[i64], remove: &[i64]) -> Flow<'a, ()> {
        let real = |ids: &[i64]| -> Vec<i64> { ids.iter().copied().filter(|&id| id != Category::DEFAULT_ID).collect() };
        let (manga_ids, add, remove) = (manga_ids.to_vec(), real(add), real(remove));
        Box::pin(async move {
            if manga_ids.is_empty() || (add.is_empty() && remove.is_empty()) {
                return Ok(());
            }
            let touched: Vec<i64> = add.iter().chain(&remove).copied().chain([Category::DEFAULT_ID]).collect();
            self.category_repository.update_mangas_categories(manga_ids, add, remove).await?;
            for category_id in touched {
                self.server_listeners.update_category_manga(category_id);
            }
            Ok(())
        })
    }
}
