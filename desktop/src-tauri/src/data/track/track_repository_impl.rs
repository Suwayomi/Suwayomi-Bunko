use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{
    bind_track, get_manga_track_records, get_trackers, login_tracker_credentials, login_tracker_o_auth, logout_tracker, search_tracker,
    track_progress, unbind_track, update_track, BindTrack, GetMangaTrackRecords, GetTrackers, LoginTrackerCredentials, LoginTrackerOAuth,
    LogoutTracker, SearchTracker, TrackProgress, UnbindTrack, UpdateTrack,
};
use crate::data::scalars::long_string_scalar::{int, LongString};
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::track::model::tracking::{TrackRecord, TrackSearch, TrackStatus, TrackUpdate, Tracker};
use crate::domain::track::service::track_repository::TrackRepository;

pub struct TrackRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl TrackRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

trait ToTrackRecord {
    fn to_track_record(self) -> TrackRecord;
}

macro_rules! track_record_fragment {
    ($($module:ident),+) => {$(
        impl ToTrackRecord for $module::TrackRecordFragment {
            fn to_track_record(self) -> TrackRecord {
                TrackRecord {
                    id: int(self.id),
                    tracker_id: int(self.tracker_id),
                    manga_id: self.manga_id,
                    remote_id: self.remote_id.0,
                    remote_url: self.remote_url,
                    title: self.title,
                    status: int(self.status),
                    score: self.score,
                    display_score: self.display_score,
                    last_chapter_read: self.last_chapter_read,
                    total_chapters: int(self.total_chapters),
                }
            }
        }
    )+};
}

track_record_fragment!(get_manga_track_records, bind_track, update_track);

fn to_tracker(t: get_trackers::TrackerFragment) -> Tracker {
    Tracker {
        id: int(t.id),
        name: t.name,
        icon: t.icon,
        is_logged_in: t.is_logged_in,
        is_token_expired: t.is_token_expired,
        auth_url: t.auth_url,
        scores: t.scores,
        statuses: t.statuses.into_iter().map(|s| TrackStatus { value: int(s.value), name: s.name }).collect(),
        supports_track_deletion: t.supports_track_deletion,
    }
}

impl TrackRepository for TrackRepositoryImpl {
    fn trackers(&self) -> Flow<'_, Vec<Tracker>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetTrackers>(get_trackers::Variables).await?;
            Ok(data.trackers.nodes.into_iter().map(to_tracker).collect())
        })
    }

    fn records(&self, manga_id: i64) -> Flow<'_, Vec<TrackRecord>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetMangaTrackRecords>(get_manga_track_records::Variables { manga_id }).await?;
            Ok(data.manga.track_records.nodes.into_iter().map(ToTrackRecord::to_track_record).collect())
        })
    }

    fn search(&self, tracker_id: i32, query: String) -> Flow<'_, Vec<TrackSearch>> {
        Box::pin(async move {
            let variables = search_tracker::Variables { tracker_id: tracker_id.into(), query };
            let data = self.apollo_client.query::<SearchTracker>(variables).await?;
            Ok(data
                .search_tracker
                .track_searches
                .into_iter()
                .map(|it| TrackSearch {
                    remote_id: it.remote_id.0,
                    title: it.title,
                    cover_url: it.cover_url,
                    summary: it.summary,
                    publishing_status: it.publishing_status,
                    publishing_type: it.publishing_type,
                    start_date: it.start_date,
                    total_chapters: int(it.total_chapters),
                    tracking_url: it.tracking_url,
                })
                .collect())
        })
    }

    fn bind(&self, manga_id: i64, tracker_id: i32, remote_id: i64) -> Flow<'_, TrackRecord> {
        Box::pin(async move {
            let variables = bind_track::Variables { manga_id, tracker_id: tracker_id.into(), remote_id: LongString(remote_id) };
            let data = self.apollo_client.mutation::<BindTrack>(variables).await?;
            Ok(data.bind_track.track_record.to_track_record())
        })
    }

    fn update(&self, record_id: i32, update: TrackUpdate) -> Flow<'_, Option<TrackRecord>> {
        Box::pin(async move {
            let variables = update_track::Variables {
                record_id: record_id.into(),
                status: update.status.map(i64::from),
                score_string: update.score,
                last_chapter_read: update.last_chapter_read,
            };
            let data = self.apollo_client.mutation::<UpdateTrack>(variables).await?;
            Ok(data.update_track.track_record.map(ToTrackRecord::to_track_record))
        })
    }

    fn sync_progress(&self, manga_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<TrackProgress>(track_progress::Variables { manga_id }).await?;
            Ok(())
        })
    }

    fn unbind(&self, record_id: i32, delete_remote: bool) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = unbind_track::Variables { record_id: record_id.into(), delete_remote_track: Some(delete_remote) };
            self.apollo_client.mutation::<UnbindTrack>(variables).await?;
            Ok(())
        })
    }

    fn login_oauth(&self, tracker_id: i32, callback_url: String) -> Flow<'_, bool> {
        Box::pin(async move {
            let variables = login_tracker_o_auth::Variables { tracker_id: tracker_id.into(), callback_url };
            let data = self.apollo_client.mutation::<LoginTrackerOAuth>(variables).await?;
            Ok(data.login_tracker_o_auth.is_logged_in)
        })
    }

    fn login_credentials(&self, tracker_id: i32, username: String, password: String) -> Flow<'_, bool> {
        Box::pin(async move {
            let variables = login_tracker_credentials::Variables { tracker_id: tracker_id.into(), username, password };
            let data = self.apollo_client.mutation::<LoginTrackerCredentials>(variables).await?;
            Ok(data.login_tracker_credentials.is_logged_in)
        })
    }

    fn logout(&self, tracker_id: i32) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<LogoutTracker>(logout_tracker::Variables { tracker_id: tracker_id.into() }).await?;
            Ok(())
        })
    }
}
