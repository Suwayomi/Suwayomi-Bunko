use std::sync::Arc;

use crate::core::secrets::{Preference, SecretKey, SecretPreferences};
use crate::domain::server::model::auth::Auth;

pub struct UserPreferences {
    secrets: Arc<SecretPreferences>,
}

impl UserPreferences {
    pub fn new(secrets: Arc<SecretPreferences>) -> Self {
        Self { secrets }
    }

    pub fn ui_refresh_token(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::UiRefreshToken)
    }

    pub fn ui_access_token(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::UiAccessToken)
    }

    pub fn simple_session(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::SimpleSession)
    }

    pub fn simple_username(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::SimpleUsername)
    }

    pub fn simple_password(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::SimplePassword)
    }

    pub fn credential(&self, auth: Auth) -> String {
        match auth {
            Auth::Ui => self.ui_access_token().get(),
            Auth::Simple => self.simple_session().get(),
            Auth::None | Auth::Basic => String::new(),
        }
    }
}
