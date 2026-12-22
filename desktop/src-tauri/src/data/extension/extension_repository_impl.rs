use std::sync::Arc;

use bytes::Bytes;

use crate::core::flow::Flow;
use crate::data::graphql::{
    fetch_extensions, install_extension, install_external_extension, uninstall_extension, update_extension, FetchExtensions,
    InstallExtension, InstallExternalExtension, UninstallExtension, UpdateExtension,
};
use crate::data::scalars::long_string_scalar::Upload;
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::{ApolloClient, ApolloUpload};
use crate::domain::extension::model::extension::Extension;
use crate::domain::extension::service::extension_repository::ExtensionRepository;

pub struct ExtensionRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl ExtensionRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl ExtensionRepository for ExtensionRepositoryImpl {
    fn get_extension_list(&self) -> Flow<'_, Vec<Extension>> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<FetchExtensions>(fetch_extensions::Variables).await?;
            let payload = data.fetch_extensions.answered("list the extensions")?;
            Ok(payload.extensions.into_iter().map(to_extension).collect())
        })
    }

    fn install_extension_source(&self, source: Vec<u8>, file_name: String) -> Flow<'_, ()> {
        Box::pin(async move {
            let upload = ApolloUpload {
                variable: "extensionFile",
                file_name,
                content_type: "application/octet-stream",
                content: Bytes::from(source),
            };
            let variables = install_external_extension::Variables { extension_file: Upload };
            let data = self.apollo_client.upload::<InstallExternalExtension>(variables, upload).await?;
            data.install_external_extension.answered("install the extension")?;
            Ok(())
        })
    }

    fn install_extension(&self, pkg_name: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<InstallExtension>(install_extension::Variables { pkg_name }).await?;
            Ok(())
        })
    }

    fn update_extension(&self, pkg_name: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<UpdateExtension>(update_extension::Variables { pkg_name }).await?;
            Ok(())
        })
    }

    fn uninstall_extension(&self, pkg_name: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<UninstallExtension>(uninstall_extension::Variables { pkg_name }).await?;
            Ok(())
        })
    }
}

fn to_extension(fragment: fetch_extensions::ExtensionFragment) -> Extension {
    Extension {
        name: fragment.name,
        pkg_name: fragment.pkg_name,
        version_name: fragment.version_name,
        version_code: i32::try_from(fragment.version_code).unwrap_or(i32::MAX),
        lang: fragment.lang,
        icon_url: fragment.icon_url,
        installed: fragment.is_installed,
        has_update: fragment.has_update,
        obsolete: fragment.is_obsolete,
        is_nsfw: fragment.is_nsfw,
    }
}
