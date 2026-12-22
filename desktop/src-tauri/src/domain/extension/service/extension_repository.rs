use crate::core::flow::Flow;
use crate::domain::extension::model::extension::Extension;

pub trait ExtensionRepository: Send + Sync {
    fn get_extension_list(&self) -> Flow<'_, Vec<Extension>>;

    fn install_extension_source(&self, source: Vec<u8>, file_name: String) -> Flow<'_, ()>;

    fn install_extension(&self, pkg_name: String) -> Flow<'_, ()>;

    fn update_extension(&self, pkg_name: String) -> Flow<'_, ()>;

    fn uninstall_extension(&self, pkg_name: String) -> Flow<'_, ()>;
}
