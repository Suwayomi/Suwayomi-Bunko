use crate::core::flow::forward_interactor;
use crate::domain::source::model::source_preference::SourcePreference;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    SetSourceSetting(source_repository: SourceRepository)
    fn(source_id: &str, source_preference: SourcePreference) -> () = set_source_setting(source_id, source_preference),
    "Failed to set a setting for {source_id}"
}
