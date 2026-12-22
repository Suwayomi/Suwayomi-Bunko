use crate::core::flow::Flow;
use crate::domain::global::model::global_meta::GlobalMeta;
use crate::domain::base::meta_key::MetaKey;

pub trait GlobalRepository: Send + Sync {
    fn get_global_meta(&self) -> Flow<'_, GlobalMeta>;

    fn update_global_meta(&self, key: MetaKey, value: String) -> Flow<'_, ()>;
}
