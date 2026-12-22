use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{stop_update, update_category, update_library, StopUpdate, UpdateCategory, UpdateLibrary};
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::updates::service::updates_repository::UpdatesRepository;

pub struct UpdatesRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl UpdatesRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl UpdatesRepository for UpdatesRepositoryImpl {
    fn update_library(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<UpdateLibrary>(update_library::Variables).await?;
            data.update_library_manga.map(|_| ()).answered("start the update")
        })
    }

    fn update_category(&self, category_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = update_category::Variables { categories: vec![category_id] };
            let data = self.apollo_client.mutation::<UpdateCategory>(variables).await?;
            data.update_category_manga.map(|_| ()).answered("start the update")
        })
    }

    fn stop_update(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<StopUpdate>(stop_update::Variables).await?;
            Ok(())
        })
    }
}
