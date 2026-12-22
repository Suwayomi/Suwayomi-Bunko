use std::path::Path;
use std::sync::Arc;

use crate::core::budget::MAX_EXTENSION_BYTES;
use crate::core::flow::{logged, Flow};
use crate::domain::extension::service::extension_repository::ExtensionRepository;
use crate::error::{AppError, AppResult};

pub struct InstallExtensionFile {
    extension_repository: Arc<dyn ExtensionRepository>,
}

impl InstallExtensionFile {
    pub fn new(extension_repository: Arc<dyn ExtensionRepository>) -> Self {
        Self { extension_repository }
    }

    pub async fn r#await(&self, path: &Path) -> AppResult<()> {
        logged(self.as_flow(path), || format!("Failed to install extension from {}", path.display())).await
    }

    pub fn as_flow(&self, path: &Path) -> Flow<'_, ()> {
        let path = path.to_path_buf();
        Box::pin(async move {
            let size = tokio::fs::metadata(&path).await?.len();
            if size > MAX_EXTENSION_BYTES {
                return Err(AppError::TooLarge(MAX_EXTENSION_BYTES));
            }
            let source = tokio::fs::read(&path).await?;
            self.extension_repository.install_extension_source(source, upload_file_name(&path)).await
        })
    }
}

fn upload_file_name(path: &Path) -> String {
    let name = path.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    let ext = match name.rsplit_once('.') {
        Some((_, ext)) => ext.to_owned(),
        None => "apk".to_owned(),
    };
    format!("extension.{ext}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn upload_name_keeps_the_extension_as_kotlin_does() {
        assert_eq!(upload_file_name(Path::new("/x/tachiyomi-en.mangadex-v1.4.apk")), "extension.apk");
        assert_eq!(upload_file_name(Path::new("/x/Some.Source.JAR")), "extension.JAR");
        assert_eq!(upload_file_name(Path::new("/x/noext")), "extension.apk");
    }
}
