use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::model::category::Category;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct CreateCategory {
    category_repository: Arc<dyn CategoryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl CreateCategory {
    pub fn new(category_repository: Arc<dyn CategoryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { category_repository, server_listeners }
    }

    pub async fn r#await(&self, name: &str) -> AppResult<Category> {
        logged(self.as_flow(name.to_owned()), || format!("Failed to create category {name}")).await
    }

    pub fn as_flow(&self, name: String) -> Flow<'_, Category> {
        Box::pin(async move {
            let category = self.category_repository.create_category(name).await?;
            self.server_listeners.update_category_manga(category.id);
            Ok(category)
        })
    }
}
