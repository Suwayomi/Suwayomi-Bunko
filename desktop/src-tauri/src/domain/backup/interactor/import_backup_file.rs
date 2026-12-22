use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;

use futures_util::StreamExt;

use crate::core::flow::{logged, StreamFlow};
use crate::domain::backup::model::restore_status::RestoreStatus;
use crate::domain::backup::service::backup_repository::BackupRepository;
use crate::error::{AppError, AppResult};

const POLL_INTERVAL: Duration = Duration::from_secs(1);

pub struct ImportBackupFile {
    backup_repository: Arc<dyn BackupRepository>,
}

enum Step {
    Start(PathBuf),
    Poll { id: String, status: Option<RestoreStatus>, emitted: bool },
    Done,
}

impl ImportBackupFile {
    pub fn new(backup_repository: Arc<dyn BackupRepository>) -> Self {
        Self { backup_repository }
    }

    pub async fn r#await(&self, file: &Path) -> AppResult<(String, RestoreStatus)> {
        let last = self.as_flow(file).fold(None, |_, item| async move { Some(item) });
        logged(async { last.await.unwrap_or_else(|| Err(AppError::Server("The restore reported nothing".to_owned()))) }, || {
            format!("Failed to import backup {}", file.display())
        })
        .await
    }

    pub fn as_flow(&self, file: &Path) -> StreamFlow<'_, (String, RestoreStatus)> {
        let repository = &self.backup_repository;
        Box::pin(futures_util::stream::unfold(Step::Start(file.to_path_buf()), move |step| async move {
            let (id, mut status, mut emitted) = match step {
                Step::Done => return None,
                Step::Start(file) => match repository.restore_backup(file).await {
                    Ok((id, started)) => (id, started, false),
                    Err(err) => return Some((Err(err), Step::Done)),
                },
                Step::Poll { id, status, emitted } => (id, status, emitted),
            };
            loop {
                match status {
                    Some(current) if !current.state.is_finished() => {
                        if !emitted && current.state.is_known_progress() {
                            return Some((Ok((id.clone(), current)), Step::Poll { id, status, emitted: true }));
                        }
                        tokio::time::sleep(POLL_INTERVAL).await;
                        status = match repository.restore_status(id.clone()).await {
                            Ok(next) => next,
                            Err(err) => return Some((Err(err), Step::Done)),
                        };
                        emitted = false;
                    }
                    _ => return Some((Ok((id, status.unwrap_or(RestoreStatus::UNKNOWN))), Step::Done)),
                }
            }
        }))
    }
}
