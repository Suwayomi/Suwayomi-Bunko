use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::domain::category::model::category::Category;
use crate::error::AppResult;

pub struct ReorderCategory {
    category_repository: Arc<dyn CategoryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl ReorderCategory {
    pub fn new(category_repository: Arc<dyn CategoryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { category_repository, server_listeners }
    }

    pub async fn r#await(&self, category_id: i64, position: i32) -> AppResult<Vec<Category>> {
        logged(self.as_flow(category_id, position), || format!("Failed to move category {category_id} to {position}")).await
    }

    pub fn as_flow(&self, category_id: i64, position: i32) -> Flow<'_, Vec<Category>> {
        Box::pin(async move {
            let categories = self.category_repository.reorder_category(category_id, position).await?;
            self.server_listeners.update_category_manga(category_id);
            Ok(categories)
        })
    }
}
