use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::domain::user::service::user_repository::UserRepository;
use crate::error::AppResult;

pub struct UserLoginUI {
    user_repository: Arc<dyn UserRepository>,
    user_preferences: Arc<UserPreferences>,
}

impl UserLoginUI {
    pub fn new(user_repository: Arc<dyn UserRepository>, user_preferences: Arc<UserPreferences>) -> Self {
        Self { user_repository, user_preferences }
    }

    pub async fn r#await(&self, username: &str, password: &str) -> AppResult<()> {
        logged(self.as_flow(username.to_owned(), password.to_owned()), || format!("Failed to login with user {username}")).await
    }

    pub fn as_flow(&self, username: String, password: String) -> Flow<'_, ()> {
        Box::pin(async move {
            let data = self.user_repository.login_ui(username, password).await?;
            self.user_preferences.ui_refresh_token().set(&data.refresh_token).await?;
            self.user_preferences.ui_access_token().set(&data.access_token).await
        })
    }
}
