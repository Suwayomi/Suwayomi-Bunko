use crate::core::flow::Flow;
use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::model::source::Source;
use crate::domain::source::model::source_filter::SourceFilter;
use crate::domain::source::model::source_preference::SourcePreference;

pub trait SourceRepository: Send + Sync {
    fn get_source_list(&self) -> Flow<'_, Vec<Source>>;

    fn get_source_info(&self, source_id: &str) -> Flow<'_, Source>;

    fn get_popular_manga(&self, source_id: &str, page_num: i32) -> Flow<'_, MangaPage>;

    fn get_latest_manga(&self, source_id: &str, page_num: i32) -> Flow<'_, MangaPage>;

    fn get_filter_list(&self, source_id: &str) -> Flow<'_, Vec<SourceFilter>>;

    fn get_search_results(
        &self,
        source_id: &str,
        page_num: i32,
        search_term: Option<String>,
        filters: Option<Vec<SourceFilter>>,
    ) -> Flow<'_, MangaPage>;

    fn get_source_settings(&self, source_id: &str) -> Flow<'_, Vec<SourcePreference>>;

    fn set_source_setting(&self, source_id: &str, source_preference: SourcePreference) -> Flow<'_, ()>;
}
