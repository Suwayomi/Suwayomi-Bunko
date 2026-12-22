use crate::core::flow::forward_interactor;
use crate::domain::source::model::source_preference::SourcePreference;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetSourceSettings(source_repository: SourceRepository)
    fn(source_id: &str) -> Vec<SourcePreference> = get_source_settings(source_id),
    "Failed to get source settings for {source_id}"
}
