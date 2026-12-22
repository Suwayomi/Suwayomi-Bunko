use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::backup::service::backup_repository::BackupRepository;
use crate::error::AppResult;

pub struct ExportBackupFile {
    backup_repository: Arc<dyn BackupRepository>,
}

impl ExportBackupFile {
    pub fn new(backup_repository: Arc<dyn BackupRepository>) -> Self {
        Self { backup_repository }
    }

    pub async fn r#await(
        &self,
        include_categories: bool,
        include_chapters: bool) -> AppResult<(String, reqwest::Response)> {
        logged(self.as_flow(include_categories, include_chapters), || "Failed to export backup".to_owned()).await
    }

    pub fn as_flow(&self, include_categories: bool, include_chapters: bool) -> Flow<'_, (String, reqwest::Response)> {
        self.backup_repository.create_backup(include_categories, include_chapters)
    }
}
