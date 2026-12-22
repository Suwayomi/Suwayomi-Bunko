use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::domain::user::service::user_repository::UserRepository;
use crate::error::AppResult;

pub struct UserLoginSimple {
    user_repository: Arc<dyn UserRepository>,
    user_preferences: Arc<UserPreferences>,
}

impl UserLoginSimple {
    pub fn new(user_repository: Arc<dyn UserRepository>, user_preferences: Arc<UserPreferences>) -> Self {
        Self { user_repository, user_preferences }
    }

    pub async fn r#await(&self, username: &str, password: &str) -> AppResult<()> {
        logged(self.as_flow(username.to_owned(), password.to_owned()), || format!("Failed to login with user {username}")).await
    }

    pub fn as_flow(&self, username: String, password: String) -> Flow<'_, ()> {
        Box::pin(async move {
            open_session(&*self.user_repository, &self.user_preferences, username.clone(), password.clone()).await?;
            self.user_preferences.simple_username().set(&username).await?;
            self.user_preferences.simple_password().set(&password).await
        })
    }
}

pub async fn open_session(
    user_repository: &dyn UserRepository,
    user_preferences: &UserPreferences,
    username: String,
    password: String,
) -> AppResult<String> {
    let session = user_repository.login_simple(username, password).await?;
    user_preferences.simple_session().set(&session).await?;
    Ok(session)
}
