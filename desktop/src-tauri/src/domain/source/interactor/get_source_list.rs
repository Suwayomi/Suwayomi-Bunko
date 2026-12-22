use crate::core::flow::forward_interactor;
use crate::domain::source::model::source::Source;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetSourceList(source_repository: SourceRepository)
    fn() -> Vec<Source> = get_source_list(),
    "Failed to get source list"
}
