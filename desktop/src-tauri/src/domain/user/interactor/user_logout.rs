use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::error::AppResult;

pub struct UserLogout {
    user_preferences: Arc<UserPreferences>,
}

impl UserLogout {
    pub fn new(user_preferences: Arc<UserPreferences>) -> Self {
        Self { user_preferences }
    }

    pub async fn r#await(&self) -> AppResult<()> {
        logged(self.as_flow(), || "Failed to logout user".to_owned()).await
    }

    pub fn as_flow(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            let prefs = &self.user_preferences;
            prefs.ui_refresh_token().set("").await?;
            prefs.ui_access_token().set("").await?;
            prefs.simple_session().set("").await?;
            prefs.simple_username().set("").await?;
            prefs.simple_password().set("").await
        })
    }
}
