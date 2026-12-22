use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{
    get_sync_settings, last_sync_status, set_sync_settings, start_sync, GetSyncSettings, LastSyncStatus, SetSyncSettings, StartSync,
};
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::sync::model::sync_settings::{SyncSettings, SyncSettingsChange};
use crate::domain::sync::model::sync_status::{StartSyncResult, ServerSyncState, ServerSyncStatus};
use crate::domain::sync::service::sync_repository::SyncRepository;

pub struct SyncRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl SyncRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl SyncRepository for SyncRepositoryImpl {
    fn get_settings(&self) -> Flow<'_, SyncSettings> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetSyncSettings>(get_sync_settings::Variables).await?;
            Ok(data.settings.into())
        })
    }

    fn set_settings(&self, change: SyncSettingsChange) -> Flow<'_, SyncSettings> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<SetSyncSettings>(to_variables(change)).await?;
            Ok(data.set_settings.settings.into())
        })
    }

    fn last_status(&self) -> Flow<'_, Option<ServerSyncStatus>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<LastSyncStatus>(last_sync_status::Variables).await?;
            Ok(data.last_sync_status.map(to_status))
        })
    }

    fn start(&self) -> Flow<'_, StartSyncResult> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<StartSync>(start_sync::Variables).await?;
            Ok(match data.start_sync.result {
                start_sync::StartSyncResult::SUCCESS => StartSyncResult::Success,
                start_sync::StartSyncResult::SYNC_IN_PROGRESS => StartSyncResult::SyncInProgress,
                start_sync::StartSyncResult::SYNC_DISABLED => StartSyncResult::SyncDisabled,
                start_sync::StartSyncResult::Other(_) => StartSyncResult::Unknown,
            })
        })
    }
}

macro_rules! sync_settings_fragment {
    ($($module:ident),+) => {$(
        impl From<$module::SyncSettingsFragment> for SyncSettings {
            fn from(s: $module::SyncSettingsFragment) -> Self {
                Self {
                    enabled: s.sync_yomi_enabled,
                    host: s.sync_yomi_host,
                    api_key_set: !s.sync_yomi_api_key.trim().is_empty(),
                    interval_minutes: minutes_of(&s.sync_interval),
                    manga: s.sync_data_manga,
                    chapters: s.sync_data_chapters,
                    categories: s.sync_data_categories,
                    history: s.sync_data_history,
                    tracking: s.sync_data_tracking,
                }
            }
        }
    )+};
}

sync_settings_fragment!(get_sync_settings, set_sync_settings);

fn to_variables(change: SyncSettingsChange) -> set_sync_settings::Variables {
    let trimmed = |text: Option<String>| text.map(|text| text.trim().to_owned());
    set_sync_settings::Variables {
        sync_yomi_enabled: change.enabled,
        sync_yomi_host: trimmed(change.host),
        sync_yomi_api_key: trimmed(change.api_key),
        sync_interval: change.interval_minutes.map(|minutes| format!("PT{minutes}M")),
        sync_data_manga: change.manga,
        sync_data_chapters: change.chapters,
        sync_data_categories: change.categories,
        sync_data_history: change.history,
        sync_data_tracking: change.tracking,
    }
}

fn to_status(status: last_sync_status::LastSyncStatusLastSyncStatus) -> ServerSyncStatus {
    use last_sync_status::SyncState as Wire;
    let state = match status.state {
        Wire::STARTED => ServerSyncState::Started,
        Wire::CREATING_BACKUP => ServerSyncState::CreatingBackup,
        Wire::DOWNLOADING => ServerSyncState::Downloading,
        Wire::MERGING => ServerSyncState::Merging,
        Wire::UPLOADING => ServerSyncState::Uploading,
        Wire::RESTORING => ServerSyncState::Restoring,
        Wire::SUCCESS => ServerSyncState::Success,
        Wire::ERROR => ServerSyncState::Error,
        Wire::Other(_) => ServerSyncState::Unknown,
    };
    ServerSyncStatus {
        state,
        running: !matches!(state, ServerSyncState::Success | ServerSyncState::Error | ServerSyncState::Unknown),
        start_date: status.start_date.0,
        end_date: status.end_date.map(|date| date.0),
        error_message: status.error_message,
    }
}

fn minutes_of(duration: &str) -> u32 {
    let mut seconds = 0.0;
    let mut number = String::new();
    for c in duration.trim_start_matches("PT").chars() {
        let unit = match c {
            'H' => 3600.0,
            'M' => 60.0,
            'S' => 1.0,
            _ => {
                number.push(c);
                continue;
            }
        };
        seconds += std::mem::take(&mut number).parse::<f64>().unwrap_or(0.0) * unit;
    }
    if seconds > 0.0 {
        (seconds / 60.0).floor().max(1.0) as u32
    } else {
        0
    }
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::{minutes_of, to_status, to_variables};
    use crate::data::graphql::{get_sync_settings, last_sync_status};
    use crate::domain::sync::model::sync_settings::{SyncSettings, SyncSettingsChange};
    use crate::domain::sync::model::sync_status::ServerSyncState;

    #[test]
    fn intervals_read_as_whole_minutes() {
        let read = ["PT0S", "PT30M", "PT1H30M", "PT24H", "PT1M30.5S", "PT20S", "-PT5M", ""].map(minutes_of);
        assert_eq!(read, [0, 30, 90, 1440, 1, 1, 0, 0]);
    }

    #[test]
    fn the_api_key_never_leaves_the_repository() {
        let fragment: get_sync_settings::SyncSettingsFragment = serde_json::from_value(json!({
            "syncDataCategories": true, "syncDataChapters": true, "syncDataHistory": false, "syncDataManga": true,
            "syncDataTracking": true, "syncInterval": "PT3H", "syncYomiApiKey": "secret", "syncYomiEnabled": true,
            "syncYomiHost": "http://sync",
        }))
        .unwrap();
        let settings = SyncSettings::from(fragment);
        assert!(settings.api_key_set && !settings.history);
        assert_eq!(settings.interval_minutes, 180);
        assert!(!serde_json::to_string(&settings).unwrap().contains("secret"));
    }

    #[test]
    fn only_the_changed_settings_are_sent() {
        let change = SyncSettingsChange { host: Some(" http://sync ".to_owned()), interval_minutes: Some(0), ..Default::default() };
        let sent = serde_json::to_value(to_variables(change)).unwrap();
        let sent: Vec<_> = sent.as_object().unwrap().iter().filter(|(_, v)| !v.is_null()).collect();
        assert_eq!(sent, [(&"syncInterval".to_owned(), &json!("PT0M")), (&"syncYomiHost".to_owned(), &json!("http://sync"))]);
    }

    #[test]
    fn a_state_this_app_does_not_know_is_not_running() {
        let status = |state: &str| {
            let wire: last_sync_status::ResponseData =
                serde_json::from_value(json!({"lastSyncStatus": {"startDate": "1", "endDate": null, "errorMessage": null, "state": state}})).unwrap();
            to_status(wire.last_sync_status.unwrap())
        };
        assert!(status("MERGING").running);
        assert!(!status("ERROR").running);
        assert_eq!((status("NEWER").state, status("NEWER").running), (ServerSyncState::Unknown, false));
    }
}
