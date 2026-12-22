use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::model::source_filter::SourceFilter;
use crate::domain::source::service::source_repository::SourceRepository;
use crate::error::AppResult;

pub struct GetSearchManga {
    source_repository: Arc<dyn SourceRepository>,
}

impl GetSearchManga {
    pub fn new(source_repository: Arc<dyn SourceRepository>) -> Self {
        Self { source_repository }
    }

    pub async fn r#await(
        &self,
        source_id: &str,
        page: i32,
        search_term: Option<&str>,
        filters: Option<Vec<SourceFilter>>,
    ) -> AppResult<MangaPage> {
        logged(self.as_flow(source_id, page, search_term, filters), || {
            format!("Failed to get search results from {source_id} on page {page} with query '{}'", search_term.unwrap_or(""))
        })
        .await
    }

    pub fn as_flow(
        &self,
        source_id: &str,
        page: i32,
        search_term: Option<&str>,
        filters: Option<Vec<SourceFilter>>,
    ) -> Flow<'_, MangaPage> {
        let search_term = search_term.filter(|term| !term.trim().is_empty()).map(str::to_owned);
        self.source_repository.get_search_results(source_id, page, search_term, filters)
    }
}
