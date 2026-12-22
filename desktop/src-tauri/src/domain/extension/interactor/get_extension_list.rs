use crate::core::flow::forward_interactor;
use crate::domain::extension::model::extension::Extension;
use crate::domain::extension::service::extension_repository::ExtensionRepository;

forward_interactor! {
    GetExtensionList(extension_repository: ExtensionRepository)
    fn() -> Vec<Extension> = get_extension_list(),
    "Failed to get extension list"
}
