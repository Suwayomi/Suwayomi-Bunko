use std::sync::Arc;

use super::set_manga_meta_value::SetMangaMetaValue;
use crate::core::flow::{logged, Flow};
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::base::meta_key::MetaKey;
use crate::error::AppResult;

pub struct SetChapterListOptions {
    set_manga_meta_value: Arc<SetMangaMetaValue>,
}

impl SetChapterListOptions {
    pub fn new(set_manga_meta_value: Arc<SetMangaMetaValue>) -> Self {
        Self { set_manga_meta_value }
    }

    pub async fn r#await(&self, manga_id: i64, options: Option<&ChapterListOptions>) -> AppResult<()> {
        logged(self.as_flow(manga_id, options), || format!("Failed to set chapter list options for {manga_id}")).await
    }

    pub fn as_flow(&self, manga_id: i64, options: Option<&ChapterListOptions>) -> Flow<'_, ()> {
        let value = options.map(serde_json::to_string).transpose();
        Box::pin(async move { self.set_manga_meta_value.as_flow(manga_id, MetaKey::ChapterOptions, value?).await })
    }
}
