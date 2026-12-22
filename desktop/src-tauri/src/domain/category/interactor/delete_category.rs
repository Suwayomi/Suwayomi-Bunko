use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct DeleteCategory {
    category_repository: Arc<dyn CategoryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl DeleteCategory {
    pub fn new(category_repository: Arc<dyn CategoryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { category_repository, server_listeners }
    }

    pub async fn r#await(&self, category_id: i64) -> AppResult<()> {
        logged(self.as_flow(category_id), || format!("Failed to delete category {category_id}")).await
    }

    pub fn as_flow(&self, category_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            self.category_repository.delete_category(category_id).await?;
            self.server_listeners.update_category_manga(category_id);
            Ok(())
        })
    }
}
