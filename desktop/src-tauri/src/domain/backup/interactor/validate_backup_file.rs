use std::path::Path;

use crate::core::flow::forward_interactor;
use crate::domain::backup::model::backup_validation_result::BackupValidationResult;
use crate::domain::backup::service::backup_repository::BackupRepository;

forward_interactor! {
    ValidateBackupFile(backup_repository: BackupRepository)
    fn(file: &Path) -> BackupValidationResult = validate_backup(file.to_path_buf()),
    "Failed to validate backup {}", file.display()
}
