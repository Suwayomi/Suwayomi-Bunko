use crate::core::flow::forward_interactor;
use crate::domain::extension::model::extension::Extension;
use crate::domain::extension::service::extension_repository::ExtensionRepository;

forward_interactor! {
    UpdateExtension(extension_repository: ExtensionRepository)
    fn(extension: &Extension) -> () = update_extension(extension.pkg_name.clone()),
    "Failed to update extension {}", extension.pkg_name
}
