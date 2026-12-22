use crate::core::flow::forward_interactor;
use crate::domain::extension::model::extension::Extension;
use crate::domain::extension::service::extension_repository::ExtensionRepository;

forward_interactor! {
    UninstallExtension(extension_repository: ExtensionRepository)
    fn(extension: &Extension) -> () = uninstall_extension(extension.pkg_name.clone()),
    "Failed to uninstall extension {}", extension.pkg_name
}
