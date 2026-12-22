use std::sync::{Arc, OnceLock};
use std::time::{Duration, Instant};

use tokio::sync::Mutex;

use super::user_login_simple::open_session;
use crate::core::flow::{logged, Flow};
use crate::domain::server::model::auth::Auth;
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::domain::user::service::user_repository::UserRepository;
use crate::error::AppResult;

pub type LazyUserRefreshUI = Arc<OnceLock<Arc<UserRefreshUI>>>;

const FAILURE_MEMORY: Duration = Duration::from_secs(30);

struct Failure {
    credential: String,
    at: Instant,
}

pub struct UserRefreshUI {
    user_repository: Arc<dyn UserRepository>,
    user_preferences: Arc<UserPreferences>,
    last_failure: Mutex<Option<Failure>>,
}

impl UserRefreshUI {
    pub fn new(user_repository: Arc<dyn UserRepository>, user_preferences: Arc<UserPreferences>) -> Self {
        Self { user_repository, user_preferences, last_failure: Mutex::new(None) }
    }

    pub async fn r#await(&self) -> AppResult<String> {
        logged(self.as_flow(), || "Failed to refresh user".to_owned()).await
    }

    pub fn as_flow(&self) -> Flow<'_, String> {
        Box::pin(async move {
            let token = self.user_repository.refresh_ui(self.user_preferences.ui_refresh_token().get()).await?;
            self.user_preferences.ui_access_token().set(&token).await?;
            Ok(token)
        })
    }

    pub async fn recover(&self, auth: Auth, stale_credential: &str) -> Option<String> {
        match auth {
            Auth::Ui => self.recover_ui(stale_credential).await,
            Auth::Simple => self.recover_simple(stale_credential).await,
            Auth::None | Auth::Basic => None,
        }
    }

    async fn recover_ui(&self, stale_token: &str) -> Option<String> {
        let mut last_failure = self.last_failure.lock().await;
        let current = self.user_preferences.ui_access_token().get();
        if !current.is_empty() && current != stale_token {
            return Some(current);
        }
        if !self.user_preferences.ui_refresh_token().is_set() || recently_failed(last_failure.as_ref(), stale_token) {
            return None;
        }
        let renewed = self.r#await().await.ok();
        if renewed.is_none() {
            *last_failure = Some(Failure { credential: stale_token.to_owned(), at: Instant::now() });
        }
        renewed
    }

    async fn recover_simple(&self, stale_session: &str) -> Option<String> {
        let mut last_failure = self.last_failure.lock().await;
        let current = self.user_preferences.simple_session().get();
        if !current.is_empty() && current != stale_session {
            return Some(current);
        }
        let username = self.user_preferences.simple_username().get();
        if username.is_empty() || recently_failed(last_failure.as_ref(), stale_session) {
            return None;
        }
        tracing::info!("Session expired, logging in again");
        let password = self.user_preferences.simple_password().get();
        let renewed = open_session(&*self.user_repository, &self.user_preferences, username, password);
        let renewed = logged(renewed, || "Failed to renew simple_login session".to_owned()).await.ok();
        if renewed.is_none() {
            *last_failure = Some(Failure { credential: stale_session.to_owned(), at: Instant::now() });
        }
        renewed
    }
}

fn recently_failed(last_failure: Option<&Failure>, credential: &str) -> bool {
    last_failure.is_some_and(|f| f.credential == credential && f.at.elapsed() < FAILURE_MEMORY)
}
