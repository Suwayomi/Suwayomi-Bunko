use std::sync::Arc;

use crate::domain::user::interactor::user_refresh_ui::LazyUserRefreshUI;
use crate::core::secrets::{SecretPreferences, SecretStore};
use crate::data::category::category_repository_impl::CategoryRepositoryImpl;
use crate::data::chapter::chapter_repository_impl::ChapterRepositoryImpl;
use crate::data::global::global_repository_impl::GlobalRepositoryImpl;
use crate::data::library::library_repository_impl::LibraryRepositoryImpl;
use crate::data::manga::manga_repository_impl::MangaRepositoryImpl;
use crate::data::backup::backup_repository_impl::BackupRepositoryImpl;
use crate::data::settings::settings_repository_impl::SettingsRepositoryImpl;
use crate::data::sync::sync_repository_impl::SyncRepositoryImpl;
use crate::data::track::track_repository_impl::TrackRepositoryImpl;
use crate::data::source::source_repository_impl::SourceRepositoryImpl;
use crate::data::user::user_repository_impl::UserRepositoryImpl;
use crate::data::util::apollo_auth_interceptor::ApolloAuthInterceptor;
use crate::data::util::apollo_reachability_interceptor::ApolloReachabilityInterceptor;
use crate::data::util::apollo_retry_interceptor::ApolloRetryInterceptor;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::global::service::global_repository::GlobalRepository;
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::server::http_client::{ExternalHttp, Http};
use crate::domain::server::server_reachability::ServerReachability;
use crate::domain::server::service::server_preferences::ServerPreferences;
use crate::domain::ui::service::ui_preferences::UiPreferences;
use crate::domain::download::service::download_repository::DownloadRepository;
use crate::data::download::download_repository_impl::DownloadRepositoryImpl;
use crate::data::util::web_socket_network_transport::WebSocketNetworkTransport;
use crate::data::extension::extension_repository_impl::ExtensionRepositoryImpl;
use crate::data::updates::updates_repository_impl::UpdatesRepositoryImpl;
use crate::domain::updates::service::updates_repository::UpdatesRepository;
use crate::domain::extension::service::extension_repository::ExtensionRepository;
use crate::domain::backup::service::backup_repository::BackupRepository;
use crate::domain::settings::service::settings_repository::SettingsRepository;
use crate::domain::sync::service::sync_repository::SyncRepository;
use crate::domain::track::service::track_repository::TrackRepository;
use crate::domain::source::service::source_repository::SourceRepository;
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::domain::user::service::user_repository::UserRepository;
use crate::error::AppResult;
use crate::state::AppSettings;

pub struct DataComponent {
    pub server_preferences: Arc<ServerPreferences>,
    pub user_preferences: Arc<UserPreferences>,
    pub ui_preferences: Arc<UiPreferences>,
    pub server_reachability: Arc<ServerReachability>,
    pub http: Arc<Http>,
    pub http_no_auth: Arc<Http>,
    pub external_http: Arc<ExternalHttp>,
    pub apollo_auth_interceptor: Arc<ApolloAuthInterceptor>,
    pub user_refresh_ui: LazyUserRefreshUI,
    pub apollo_app_client: Arc<ApolloClient>,
    pub apollo_app_client_no_auth: Arc<ApolloClient>,
    pub user_repository: Arc<dyn UserRepository>,
    pub settings_repository: Arc<dyn SettingsRepository>,
    pub backup_repository: Arc<dyn BackupRepository>,
    pub category_repository: Arc<dyn CategoryRepository>,
    pub chapter_repository: Arc<dyn ChapterRepository>,
    pub library_repository: Arc<dyn LibraryRepository>,
    pub manga_repository: Arc<dyn MangaRepository>,
    pub download_repository: Arc<dyn DownloadRepository>,
    pub global_repository: Arc<dyn GlobalRepository>,
    pub source_repository: Arc<dyn SourceRepository>,
    pub extension_repository: Arc<dyn ExtensionRepository>,
    pub updates_repository: Arc<dyn UpdatesRepository>,
    pub sync_repository: Arc<dyn SyncRepository>,
    pub track_repository: Arc<dyn TrackRepository>,
}

impl DataComponent {
    pub fn new(settings: &AppSettings, secrets: Arc<SecretStore>) -> AppResult<Self> {
        let secrets = SecretPreferences::load(secrets);
        let server_preferences = Arc::new(ServerPreferences::new(settings, Arc::clone(&secrets)));
        let user_preferences = Arc::new(UserPreferences::new(secrets));
        let server_reachability = Arc::new(ServerReachability::default());
        let user_refresh_ui = LazyUserRefreshUI::default();
        let http = Arc::new(Http::new(true, Arc::clone(&server_preferences), Arc::clone(&user_preferences), Arc::clone(&user_refresh_ui))?);
        let http_no_auth =
            Arc::new(Http::new(false, Arc::clone(&server_preferences), Arc::clone(&user_preferences), Arc::clone(&user_refresh_ui))?);
        let apollo_auth_interceptor = Arc::new(ApolloAuthInterceptor::new(
            Arc::clone(&user_preferences),
            Arc::clone(&server_preferences),
            Arc::clone(&user_refresh_ui),
        ));
        let apollo_app_client = Arc::new(
            ApolloClient::builder(Arc::clone(&http_no_auth))
                .add_interceptor(Arc::new(ApolloReachabilityInterceptor::new(Arc::clone(&server_reachability))))
                .add_interceptor(Arc::new(ApolloRetryInterceptor))
                .add_interceptor(apollo_auth_interceptor.clone())
                .subscription_network_transport(
                    WebSocketNetworkTransport::new(Arc::clone(&http_no_auth)),
                    Some(Arc::clone(&apollo_auth_interceptor)),
                )
                .build(),
        );
        let apollo_app_client_no_auth =
            Arc::new(ApolloClient::builder(Arc::clone(&http_no_auth)).add_interceptor(Arc::new(ApolloRetryInterceptor)).build());
        Ok(Self {
            user_repository: Arc::new(UserRepositoryImpl::new(Arc::clone(&apollo_app_client_no_auth), Arc::clone(&http_no_auth))),
            settings_repository: Arc::new(SettingsRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            backup_repository: Arc::new(BackupRepositoryImpl::new(Arc::clone(&apollo_app_client), Arc::clone(&http))),
            category_repository: Arc::new(CategoryRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            chapter_repository: Arc::new(ChapterRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            library_repository: Arc::new(LibraryRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            manga_repository: Arc::new(MangaRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            download_repository: Arc::new(DownloadRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            global_repository: Arc::new(GlobalRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            source_repository: Arc::new(SourceRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            extension_repository: Arc::new(ExtensionRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            updates_repository: Arc::new(UpdatesRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            sync_repository: Arc::new(SyncRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            track_repository: Arc::new(TrackRepositoryImpl::new(Arc::clone(&apollo_app_client))),
            ui_preferences: Arc::new(UiPreferences::new(settings)),
            external_http: Arc::new(ExternalHttp::new(Arc::clone(&server_preferences))),
            server_preferences,
            user_preferences,
            user_refresh_ui,
            server_reachability,
            http,
            http_no_auth,
            apollo_auth_interceptor,
            apollo_app_client,
            apollo_app_client_no_auth,
        })
    }

    pub fn server_settings_changed(&self, settings: &AppSettings) -> AppResult<bool> {
        if !self.server_preferences.update(settings) {
            return Ok(false);
        }
        self.http.refresh()?;
        self.http_no_auth.refresh()?;
        self.server_reachability.report_reachable();
        Ok(true)
    }
}
