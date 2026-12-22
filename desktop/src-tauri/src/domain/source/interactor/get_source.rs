use crate::core::flow::forward_interactor;
use crate::domain::source::model::source::Source;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetSource(source_repository: SourceRepository)
    fn(source_id: &str) -> Source = get_source_info(source_id),
    "Failed to get source {source_id}"
}
