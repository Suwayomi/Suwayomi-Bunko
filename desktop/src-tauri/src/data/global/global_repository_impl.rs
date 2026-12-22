use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{get_global_meta, set_global_meta, GetGlobalMeta, SetGlobalMeta};
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::global::model::global_meta::GlobalMeta;
use crate::domain::global::service::global_repository::GlobalRepository;
use crate::domain::base::meta_key::MetaKey;

pub struct GlobalRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl GlobalRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl GlobalRepository for GlobalRepositoryImpl {
    fn get_global_meta(&self) -> Flow<'_, GlobalMeta> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetGlobalMeta>(get_global_meta::Variables {}).await?;
            let value = |key: &str| data.metas.nodes.iter().find(|m| m.key == key).map(|m| m.value.trim().to_owned());
            Ok(GlobalMeta {
                history_cleared_at: value(MetaKey::HistoryClearedAt.as_str()).and_then(|v| v.parse().ok()).unwrap_or(0),
            })
        })
    }

    fn update_global_meta(&self, key: MetaKey, value: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<SetGlobalMeta>(set_global_meta::Variables { key: key.as_str().to_owned(), value }).await?;
            Ok(())
        })
    }
}
