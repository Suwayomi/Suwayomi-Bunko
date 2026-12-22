use crate::core::flow::forward_interactor;
use crate::domain::extension::model::extension::Extension;
use crate::domain::extension::service::extension_repository::ExtensionRepository;

forward_interactor! {
    InstallExtension(extension_repository: ExtensionRepository)
    fn(extension: &Extension) -> () = install_extension(extension.pkg_name.clone()),
    "Failed to install extension {}", extension.pkg_name
}
