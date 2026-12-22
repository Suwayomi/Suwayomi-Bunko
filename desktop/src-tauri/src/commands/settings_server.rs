use serde::{Deserialize, Serialize};
use tauri::State;

use crate::commands::app::save_settings;
use crate::domain::server::credential_origins::credential_origins;
use crate::domain::server::model::auth::Auth;
use crate::domain::server::model::proxy::Proxy;
use crate::domain::server::server_failover::has_explicit_port;
use crate::domain::server::service::server_preferences::ServerValues;
use crate::domain::settings::model::about::About;
use crate::domain::settings::model::set_settings_input::SetSettingsInput;
use crate::domain::settings::model::settings::Settings;
use crate::error::AppResult;
use crate::events::Toast;
use crate::state::SettingsPatch;
use crate::ManagedServices;

#[derive(Debug, Clone, Deserialize, specta::Type)]
pub struct ConnectionForm {
    pub server_url: String,
    pub server_port: Option<u16>,
    pub server_path_prefix: String,
    pub server_fallback_url: String,
    pub auth: Auth,
    pub auth_username: String,
    pub proxy: Proxy,
    pub proxy_host: String,
    pub proxy_port: u16,
}

#[derive(Debug, Serialize, specta::Type)]
pub struct AccountState {
    pub has_session: bool,
    pub has_password: bool,
}

#[derive(Debug, Serialize, specta::Type)]
pub struct SavedConnection {
    pub server_port: u16,
    pub signed_out: bool,
    pub server_configured: bool,
    pub account: AccountState,
}

#[tauri::command]
#[specta::specta]
pub async fn account_state(services: State<'_, ManagedServices>) -> AppResult<AccountState> {
    Ok(account(&services))
}

fn account(services: &ManagedServices) -> AccountState {
    let user = &services.data.user_preferences;
    AccountState {
        has_session: user.ui_access_token().is_set() || user.simple_session().is_set(),
        has_password: services.data.server_preferences.auth_password().is_set() || user.simple_password().is_set(),
    }
}

#[tauri::command]
#[specta::specta]
pub async fn save_connection(services: State<'_, ManagedServices>, form: ConnectionForm) -> AppResult<SavedConnection> {
    let server_url = form.server_url.trim().to_owned();
    let server_path_prefix = form.server_path_prefix.trim().to_owned();
    let server_fallback_url = form.server_fallback_url.trim().to_owned();
    let preferences = &services.data.server_preferences;
    let port = match form.server_port {
        Some(port) => port,
        None => match services.domain.detect_server_port.r#await(&server_url, &server_path_prefix).await {
            Some(port) => port,
            None => undetected_port(&server_url, preferences.read(|v| v.port)),
        },
    };
    let before = preferences.read(ServerValues::clone);
    let origins = credential_origins(&before.server, before.port, &before.path_prefix, &before.fallback_server);
    let moved = credential_origins(&server_url, port, &server_path_prefix, &server_fallback_url).moved_from(&origins);
    let had_credentials = account(&services).has_session || account(&services).has_password;
    if moved {
        forget_credentials(&services).await?;
    }
    save_settings(
        &services,
        SettingsPatch {
            server_url: Some(server_url),
            server_port: Some(port),
            server_path_prefix: Some(server_path_prefix),
            server_fallback_url: Some(server_fallback_url),
            auth: Some(form.auth),
            auth_username: Some(form.auth_username.trim().to_owned()),
            proxy: Some(form.proxy),
            proxy_host: Some(form.proxy_host.trim().to_owned()),
            proxy_port: Some(form.proxy_port),
            ..SettingsPatch::default()
        },
    )
    .await?;
    let signed_out = moved && had_credentials;
    if signed_out {
        services.state.events.publish(Toast::ok("Signed out because the server address changed"));
    }
    services.domain.reader_progress_sync.credentials_changed();
    if preferences.read(|now| is_another_server(&before, now)) {
        services.domain.download_service.forget_server();
        services.domain.library_update_service.forget_server();
    }
    services.domain.server_subscriptions.restart_all();
    Ok(SavedConnection {
        server_port: port,
        signed_out,
        server_configured: preferences.server_url().is_some(),
        account: account(&services),
    })
}

fn is_another_server(before: &ServerValues, now: &ServerValues) -> bool {
    before.server_url() != now.server_url()
}

fn undetected_port(server_url: &str, saved: u16) -> u16 {
    if has_explicit_port(server_url) {
        0
    } else {
        saved
    }
}

#[tauri::command]
#[specta::specta]
pub async fn sign_in(services: State<'_, ManagedServices>, username: String, password: String) -> AppResult<AccountState> {
    let username = username.trim().to_owned();
    save_settings(&services, SettingsPatch { auth_username: Some(username.clone()), ..SettingsPatch::default() }).await?;
    match services.data.server_preferences.auth() {
        Auth::Ui => services.domain.user_login_ui.r#await(&username, &password).await?,
        Auth::Simple => services.domain.user_login_simple.r#await(&username, &password).await?,
        Auth::Basic => services.data.server_preferences.auth_password().set(&password).await?,
        Auth::None => {}
    }
    services.domain.reader_progress_sync.credentials_changed();
    services.domain.server_subscriptions.restart_all();
    services.domain.about_server.r#await().await?;
    Ok(account(&services))
}

#[tauri::command]
#[specta::specta]
pub async fn sign_out(services: State<'_, ManagedServices>) -> AppResult<AccountState> {
    forget_credentials(&services).await?;
    Ok(account(&services))
}

#[tauri::command]
#[specta::specta]
pub async fn check_connection(services: State<'_, ManagedServices>) -> AppResult<About> {
    services.domain.about_server.r#await().await
}

#[derive(Serialize, specta::Type)]
pub struct HostSettings {
    pub settings: Settings,
    pub auth_password_set: bool,
    pub socks_proxy_password_set: bool,
}

#[tauri::command]
#[specta::specta]
pub async fn get_server_settings(services: State<'_, ManagedServices>) -> AppResult<HostSettings> {
    host_settings(&services).await
}

async fn host_settings(services: &ManagedServices) -> AppResult<HostSettings> {
    let settings = services.domain.get_settings.r#await().await?;
    Ok(HostSettings {
        auth_password_set: !settings.auth_password.is_empty(),
        socks_proxy_password_set: !settings.socks_proxy_password.is_empty(),
        settings,
    })
}

#[tauri::command]
#[specta::specta]
pub async fn set_server_settings(services: State<'_, ManagedServices>, input: SetSettingsInput) -> AppResult<HostSettings> {
    services.domain.set_settings.r#await(input).await?;
    host_settings(&services).await
}

async fn forget_credentials(services: &ManagedServices) -> AppResult<()> {
    services.domain.user_logout.r#await().await?;
    services.data.server_preferences.auth_password().set("").await
}

#[derive(Debug, Serialize, specta::Type)]
pub struct AddressCheck {
    pub resolved: Option<String>,
    pub fallback_valid: bool,
}

#[tauri::command]
#[specta::specta]
pub fn check_server_address(server_url: String, server_port: u16, server_path_prefix: String, server_fallback_url: String) -> AddressCheck {
    let resolved = crate::domain::server::model::server_url_preference::parse_server_url(&server_url, server_port, server_path_prefix.trim());
    let fallback_valid = server_fallback_url.trim().is_empty()
        || resolved.as_ref().is_some_and(|primary| crate::domain::server::server_failover::parse_fallback_origin(&server_fallback_url, primary).is_some());
    AddressCheck { resolved: resolved.map(|url| url.to_string()), fallback_valid }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_another_address_is_another_server() {
        let home = ServerValues {
            server: "nas".to_owned(),
            port: 4567,
            path_prefix: "bunko".to_owned(),
            fallback_server: "10.0.0.2".to_owned(),
            ..ServerValues::default()
        };
        let after = |change: fn(&mut ServerValues)| {
            let mut now = home.clone();
            change(&mut now);
            is_another_server(&home, &now)
        };
        assert!(after(|v| v.server = "other".to_owned()));
        assert!(after(|v| v.server = "https://nas".to_owned()));
        assert!(after(|v| v.port = 4568));
        assert!(after(|v| v.path_prefix = "other".to_owned()));
        assert!(after(|v| v.server.clear()));

        assert!(!after(|_| {}));
        assert!(!after(|v| v.server = "http://NAS:4567/".to_owned()));
        assert!(!after(|v| v.fallback_server = "10.0.0.3".to_owned()));
        assert!(!after(|v| (v.auth, v.auth_username) = (Auth::Ui, "reader".to_owned())));
        assert!(!after(|v| (v.proxy, v.proxy_host, v.proxy_port) = (Proxy::HttpProxy, "10.0.0.4".to_owned(), 8080)));
    }

    #[test]
    fn the_form_is_checked_as_it_is_typed() {
        let typed = |url: &str, port: u16, prefix: &str, fallback: &str| check_server_address(url.into(), port, prefix.into(), fallback.into());
        assert_eq!(typed("192.168.1.5", 4567, "", "").resolved.as_deref(), Some("http://192.168.1.5:4567/"));
        assert_eq!(typed("https://manga.example.com", 0, "/bunko", "").resolved.as_deref(), Some("https://manga.example.com/bunko"));
        assert!(typed("", 4567, "", "").resolved.is_none());
        assert!(typed("ftp://host", 0, "", "").resolved.is_none());
        assert!(typed("192.168.1.5", 4567, "", "10.0.0.2").fallback_valid);
        assert!(!typed("192.168.1.5", 4567, "", "ftp://x").fallback_valid);
        assert!(!typed("", 4567, "", "10.0.0.2").fallback_valid);
    }
}
