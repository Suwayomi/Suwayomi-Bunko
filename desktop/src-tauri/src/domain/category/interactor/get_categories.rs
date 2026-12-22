use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::category::model::category::Category;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::error::AppResult;

pub struct GetCategories {
    category_repository: Arc<dyn CategoryRepository>,
}

impl GetCategories {
    pub fn new(category_repository: Arc<dyn CategoryRepository>) -> Self {
        Self { category_repository }
    }

    pub async fn r#await(&self, drop_default: bool) -> AppResult<Vec<Category>> {
        logged(self.as_flow(drop_default), || "Failed to get categories".to_owned()).await
    }

    pub fn as_flow(&self, drop_default: bool) -> Flow<'_, Vec<Category>> {
        Box::pin(async move {
            let categories = self.category_repository.get_categories().await?;
            Ok(if drop_default {
                categories.into_iter().filter(|c| !c.name.eq_ignore_ascii_case("default")).collect()
            } else {
                categories
            })
        })
    }
}
