use std::collections::BTreeSet;
use std::sync::{Mutex, PoisonError};

use crate::domain::track::model::tracking::Tracker;
use crate::error::AppError;

const DEAD_LOGIN: [&str; 5] = [
    "HTTP error 401",
    "Login has expired",
    "Failed to refresh account token",
    "Token is expired, re-logging required",
    "Token refresh failed",
];

#[derive(Default)]
pub struct TrackerSessions {
    logged_out: Mutex<BTreeSet<i32>>,
}

impl TrackerSessions {
    pub fn is_rejection(error: &AppError) -> bool {
        matches!(error, AppError::Rejected(text) | AppError::Server(text) if DEAD_LOGIN.iter().any(|dead| text.contains(dead)))
    }

    pub fn is_dead(tracker: &Tracker) -> bool {
        tracker.is_logged_in && tracker.is_token_expired
    }

    pub fn logged_out(&self, tracker_id: i32) {
        self.logged_out.lock().unwrap_or_else(PoisonError::into_inner).insert(tracker_id);
    }

    pub fn renewed(&self, tracker_id: i32) {
        self.logged_out.lock().unwrap_or_else(PoisonError::into_inner).remove(&tracker_id);
    }

    pub fn shown(&self, tracker: Tracker) -> Tracker {
        let gone = self.logged_out.lock().unwrap_or_else(PoisonError::into_inner).contains(&tracker.id);
        if gone || Self::is_dead(&tracker) {
            Tracker { is_logged_in: false, is_token_expired: false, ..tracker }
        } else {
            tracker
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tracker(id: i32, is_logged_in: bool, is_token_expired: bool) -> Tracker {
        Tracker {
            id,
            name: "MyAnimeList".to_owned(),
            icon: String::new(),
            is_logged_in,
            is_token_expired,
            auth_url: None,
            scores: Vec::new(),
            statuses: Vec::new(),
            supports_track_deletion: false,
        }
    }

    #[test]
    fn every_dead_login_text_the_server_sends_is_a_rejection() {
        for text in [
            "eu.kanade.tachiyomi.network.HttpException: HTTP error 401",
            "java.io.IOException: MAL: Login has expired",
            "MAL: Failed to refresh account token",
            "Token is expired, re-logging required",
            "Token refresh failed",
        ] {
            assert!(TrackerSessions::is_rejection(&AppError::Rejected(text.to_owned())), "{text}");
        }
        for err in [AppError::Rejected("HTTP error 500".to_owned()), AppError::Status(401), AppError::Validation("HTTP error 401".to_owned())] {
            assert!(!TrackerSessions::is_rejection(&err));
        }
    }

    #[test]
    fn a_dead_or_logged_out_tracker_shows_as_logged_out_until_renewed() {
        let sessions = TrackerSessions::default();
        assert!(!sessions.shown(tracker(1, true, true)).is_logged_in);
        assert!(sessions.shown(tracker(1, true, false)).is_logged_in);
        sessions.logged_out(1);
        let shown = sessions.shown(tracker(1, true, false));
        assert!(!shown.is_logged_in && !shown.is_token_expired);
        sessions.renewed(1);
        assert!(sessions.shown(tracker(1, true, false)).is_logged_in);
    }
}
