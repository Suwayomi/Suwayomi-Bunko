use std::sync::Arc;

use url::Url;

use crate::core::mirror::Mirror;
use crate::core::secrets::{Preference, SecretKey, SecretPreferences};
use crate::domain::server::model::auth::Auth;
use crate::domain::server::model::proxy::Proxy;
use crate::domain::server::model::server_url_preference::parse_server_url;
use crate::state::AppSettings;

#[derive(Debug, Clone, PartialEq, Default)]
pub struct ServerValues {
    pub server: String,
    pub port: u16,
    pub path_prefix: String,
    pub fallback_server: String,
    pub proxy: Proxy,
    pub proxy_host: String,
    pub proxy_port: u16,
    pub auth: Auth,
    pub auth_username: String,
}

impl ServerValues {
    fn of(settings: &AppSettings) -> Self {
        Self {
            server: settings.server_url.clone(),
            port: settings.server_port,
            path_prefix: settings.server_path_prefix.clone(),
            fallback_server: settings.server_fallback_url.clone(),
            proxy: settings.proxy,
            proxy_host: settings.proxy_host.clone(),
            proxy_port: settings.proxy_port,
            auth: settings.auth,
            auth_username: settings.auth_username.clone(),
        }
    }

    pub fn server_url(&self) -> Option<Url> {
        parse_server_url(&self.server, self.port, &self.path_prefix)
    }
}

pub struct ServerPreferences {
    values: Mirror<ServerValues>,
    secrets: Arc<SecretPreferences>,
}

impl ServerPreferences {
    pub fn new(settings: &AppSettings, secrets: Arc<SecretPreferences>) -> Self {
        Self { values: Mirror::new(settings, ServerValues::of), secrets }
    }

    pub fn update(&self, settings: &AppSettings) -> bool {
        self.values.update(settings)
    }

    pub fn read<T>(&self, pick: impl FnOnce(&ServerValues) -> T) -> T {
        self.values.read(pick)
    }

    pub fn server_url(&self) -> Option<Url> {
        self.read(ServerValues::server_url)
    }

    pub fn auth(&self) -> Auth {
        self.read(|v| v.auth)
    }

    pub fn auth_username(&self) -> String {
        self.read(|v| v.auth_username.clone())
    }

    pub fn auth_password(&self) -> Preference<'_> {
        self.secrets.preference(SecretKey::AuthPassword)
    }
}
