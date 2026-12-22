use std::path::PathBuf;
use std::sync::Arc;

use bytes::Bytes;

use crate::core::budget::MAX_BACKUP_BYTES;
use crate::core::flow::Flow;
use crate::data::scalars::long_string_scalar::int;
use crate::data::graphql::{
    create_backup, restore_backup, restore_status, validate_backup, CreateBackup, RestoreBackup, RestoreStatus as RestoreStatusQuery,
    ValidateBackup,
};
use crate::data::scalars::long_string_scalar::Upload;
use crate::data::util::apollo_utils::{ApolloClient, ApolloUpload};
use crate::domain::backup::model::backup_validation_result::BackupValidationResult;
use crate::domain::backup::model::restore_status::{RestoreState, RestoreStatus};
use crate::domain::backup::service::backup_repository::BackupRepository;
use crate::domain::server::http_client::{Call, Http};
use crate::error::AppError;

pub struct BackupRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
    http: Arc<Http>,
}

impl BackupRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>, http: Arc<Http>) -> Self {
        Self { apollo_client, http }
    }
}

async fn to_upload(file: PathBuf, variable: &'static str) -> Result<ApolloUpload, AppError> {
    if tokio::fs::metadata(&file).await?.len() > MAX_BACKUP_BYTES {
        return Err(AppError::TooLarge(MAX_BACKUP_BYTES));
    }
    Ok(ApolloUpload {
        variable,
        file_name: "backup.tachibk".to_owned(),
        content_type: "application/octet-stream",
        content: Bytes::from(tokio::fs::read(&file).await?),
    })
}

macro_rules! to_restore_status {
    ($module:ident, $fragment:expr) => {{
        use $module::BackupRestoreState as S;
        let fragment = $fragment;
        let state = match fragment.state {
            S::IDLE => RestoreState::Idle,
            S::SUCCESS => RestoreState::Success,
            S::FAILURE => RestoreState::Failure,
            S::RESTORING_CATEGORIES => RestoreState::RestoringCategories,
            S::RESTORING_MANGA => RestoreState::RestoringManga,
            S::RESTORING_META => RestoreState::RestoringMeta,
            S::RESTORING_SETTINGS => RestoreState::RestoringSettings,
            S::Other(_) => RestoreState::Unknown,
        };
        RestoreStatus { state, completed: int(fragment.manga_progress), total: int(fragment.total_manga) }
    }};
}

impl BackupRepository for BackupRepositoryImpl {
    fn validate_backup(&self, file: PathBuf) -> Flow<'_, BackupValidationResult> {
        Box::pin(async move {
            let upload = to_upload(file, "backup").await?;
            let variables = validate_backup::Variables { backup: Upload };
            let data = self.apollo_client.upload::<ValidateBackup>(variables, upload).await?;
            Ok(BackupValidationResult {
                missing_sources: data
                    .validate_backup
                    .missing_sources
                    .into_iter()
                    .map(|source| format!("{} ({})", source.name, source.id))
                    .collect(),
                missing_trackers: Vec::new(),
            })
        })
    }

    fn restore_backup(&self, file: PathBuf) -> Flow<'_, (String, Option<RestoreStatus>)> {
        Box::pin(async move {
            let upload = to_upload(file, "backup").await?;
            let variables = restore_backup::Variables { backup: Upload };
            let data = self.apollo_client.upload::<RestoreBackup>(variables, upload).await?;
            let restore = data.restore_backup;
            Ok((restore.id, restore.status.map(|status| to_restore_status!(restore_backup, status))))
        })
    }

    fn restore_status(&self, id: String) -> Flow<'_, Option<RestoreStatus>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<RestoreStatusQuery>(restore_status::Variables { id }).await?;
            Ok(data.restore_status.map(|status| to_restore_status!(restore_status, status)))
        })
    }

    fn create_backup(&self, include_categories: bool, include_chapters: bool) -> Flow<'_, (String, reqwest::Response)> {
        Box::pin(async move {
            let variables = create_backup::Variables { include_categories, include_chapters };
            let url = self.apollo_client.mutation::<CreateBackup>(variables).await?.create_backup.url;
            let response = self.http.send(&Call::download(url)).await?;
            let disposition = response.headers().get(reqwest::header::CONTENT_DISPOSITION).and_then(|v| v.to_str().ok());
            Ok((backup_file_name(disposition), response))
        })
    }
}

fn backup_file_name(content_disposition: Option<&str>) -> String {
    let name = content_disposition
        .and_then(|value| value.split_once("filename=").map(|(_, name)| name))
        .map(|name| name.rsplit(['/', '\\']).next().unwrap_or_default().trim().trim_matches('"').trim())
        .unwrap_or_default();
    if name.is_empty() || name == "." || name == ".." {
        format!("bunko_backup_{}.tachibk", crate::core::time::now_millis())
    } else {
        name.to_owned()
    }
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::time::Duration;

    use tokio::io::AsyncWriteExt;
    use tokio::join;
    use tokio::time::advance;

    use super::backup_file_name;
    use crate::core::files::TestDir;
    use crate::core::secrets::SecretStore;
    use crate::data::data_component::DataComponent;
    use crate::domain::server::http_client::tests::{listen, next_byte, receive, stop_the_clock};
    use crate::state::AppSettings;

    #[tokio::test(start_paused = true)]
    async fn a_backup_may_take_minutes_to_build_and_to_arrive() {
        let _clock = stop_the_clock();
        keyring::set_default_credential_builder(keyring::mock::default_credential_builder());
        let dir = TestDir::new("create-backup");
        let (listener, port) = listen().await;
        let settings = AppSettings { server_url: "http://127.0.0.1".to_owned(), server_port: port, ..AppSettings::default() };
        let data = DataComponent::new(&settings, Arc::new(SecretStore::new(&dir))).unwrap();
        let created = async { data.backup_repository.create_backup(true, true).await.unwrap() };
        let served = async {
            let mut building = receive(&listener).await;
            advance(Duration::from_secs(299)).await;
            let built = r#"{"data":{"createBackup":{"url":"/api/graphql/files/backup/1"}}}"#;
            let answer = format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\n\r\n{built}", built.len());
            building.write_all(answer.as_bytes()).await.unwrap();
            let mut download = receive(&listener).await;
            download.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n").await.unwrap();
            download
        };
        let ((_, mut backup), mut download) = join!(created, served);
        for _ in 0..2 {
            next_byte(&mut backup, &mut download).await;
        }
    }

    #[test]
    fn file_name_comes_from_content_disposition_without_folders() {
        assert_eq!(backup_file_name(Some(r#"attachment; filename="suwayomi_2026.tachibk""#)), "suwayomi_2026.tachibk");
        assert_eq!(backup_file_name(Some("attachment; filename=../../etc/x.tachibk")), "x.tachibk");
        assert_eq!(backup_file_name(Some(r#"attachment; filename="a\b.tachibk""#)), "b.tachibk");
        assert!(backup_file_name(Some("attachment; filename=..")).starts_with("bunko_backup_"));
        assert!(backup_file_name(None).ends_with(".tachibk"));
    }
}
