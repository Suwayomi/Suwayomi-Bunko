use std::path::PathBuf;

use crate::core::flow::Flow;
use crate::domain::backup::model::backup_validation_result::BackupValidationResult;
use crate::domain::backup::model::restore_status::RestoreStatus;

pub trait BackupRepository: Send + Sync {
    fn validate_backup(&self, file: PathBuf) -> Flow<'_, BackupValidationResult>;

    fn restore_backup(&self, file: PathBuf) -> Flow<'_, (String, Option<RestoreStatus>)>;

    fn restore_status(&self, id: String) -> Flow<'_, Option<RestoreStatus>>;

    fn create_backup(&self, include_categories: bool, include_chapters: bool) -> Flow<'_, (String, reqwest::Response)>;
}
