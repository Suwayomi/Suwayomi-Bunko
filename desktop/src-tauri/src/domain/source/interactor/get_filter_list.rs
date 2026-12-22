use crate::core::flow::forward_interactor;
use crate::domain::source::model::source_filter::SourceFilter;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetFilterList(source_repository: SourceRepository)
    fn(source_id: &str) -> Vec<SourceFilter> = get_filter_list(source_id),
    "Failed to get filter list for {source_id}"
}
