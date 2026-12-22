use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;

pub struct ModifyCategory {
    category_repository: Arc<dyn CategoryRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl ModifyCategory {
    pub fn new(category_repository: Arc<dyn CategoryRepository>, server_listeners: Arc<ServerListeners>) -> Self {
        Self { category_repository, server_listeners }
    }

    pub async fn r#await(&self, category_id: i64, name: &str) -> AppResult<()> {
        logged(self.as_flow(category_id, name), || format!("Failed to modify category {category_id} with options: name={name}")).await
    }

    pub fn as_flow(&self, category_id: i64, name: &str) -> Flow<'_, ()> {
        let name = name.to_owned();
        Box::pin(async move {
            self.category_repository.modify_category(category_id, name).await?;
            self.server_listeners.update_category_manga(category_id);
            Ok(())
        })
    }
}
