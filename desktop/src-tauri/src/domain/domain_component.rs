use std::sync::Arc;

use crate::data::data_component::DataComponent;
use crate::domain::category::interactor::create_category::CreateCategory;
use crate::domain::category::interactor::delete_category::DeleteCategory;
use crate::domain::category::interactor::modify_category::ModifyCategory;
use crate::domain::category::interactor::reorder_category::ReorderCategory;
use crate::domain::category::interactor::get_categories::GetCategories;
use crate::domain::category::interactor::get_manga_categories::GetMangaCategories;
use crate::domain::category::interactor::get_mangas_categories::GetMangasCategories;
use crate::domain::category::interactor::update_mangas_categories::UpdateMangasCategories;
use crate::domain::chapter::interactor::get_mangas_chapters::GetMangasChapters;
use crate::domain::chapter::service::chapter_lists::ChapterLists;
use crate::domain::manga::interactor::get_mangas::GetMangas;
use crate::domain::category::interactor::get_manga_list_from_category::GetMangaListFromCategory;
use crate::domain::chapter::interactor::get_chapter_pages::GetChapterPages;
use crate::domain::chapter::interactor::get_chapters::GetChapters;
use crate::domain::chapter::interactor::get_last_read_chapter::GetLastReadChapter;
use crate::domain::chapter::interactor::refresh_chapters::RefreshChapters;
use crate::domain::chapter::interactor::update_chapter::UpdateChapter;
use crate::domain::chapter::interactor::update_chapter_meta::UpdateChapterMeta;
use crate::domain::history::read_history::ReadHistory;
use crate::domain::library::interactor::add_manga_to_library::AddMangaToLibrary;
use crate::domain::library::interactor::get_library_manga::GetLibraryManga;
use crate::domain::library::interactor::get_library_manga_from_source::GetLibraryMangaFromSource;
use crate::domain::manga::interactor::find_migration_match::FindMigrationMatch;
use crate::domain::manga::interactor::get_duplicate_library_manga::GetDuplicateLibraryManga;
use crate::domain::manga::interactor::migrate_manga::MigrateManga;
use crate::domain::library::interactor::remove_manga_from_library::RemoveMangaFromLibrary;
use crate::domain::manga::interactor::get_manga::GetManga;
use crate::domain::manga::interactor::refresh_manga::RefreshManga;
use crate::domain::manga::interactor::set_chapter_list_options::SetChapterListOptions;
use crate::domain::manga::interactor::set_manga_meta_value::SetMangaMetaValue;
use crate::domain::manga::interactor::update_manga_meta::UpdateMangaMeta;
use crate::domain::base::server_subscriptions::ServerSubscriptions;
use crate::domain::library::service::library_update_service::LibraryUpdateService;
use crate::domain::updates::interactor::update_category::UpdateCategory;
use crate::domain::updates::interactor::stop_update::StopUpdate;
use crate::domain::updates::interactor::update_library::UpdateLibrary;
use crate::domain::chapter::interactor::delete_chapter_download::DeleteChapterDownload;
use crate::domain::download::interactor::auto_delete_downloads::AutoDeleteDownloads;
use crate::domain::download::interactor::batch_chapter_download::BatchChapterDownload;
use crate::domain::download::interactor::clear_download_queue::ClearDownloadQueue;
use crate::domain::download::interactor::queue_chapter_download::QueueChapterDownload;
use crate::domain::download::interactor::reorder_chapter_download::ReorderChapterDownload;
use crate::domain::download::interactor::start_downloading::StartDownloading;
use crate::domain::download::interactor::stop_chapter_download::StopChapterDownload;
use crate::domain::download::interactor::stop_downloading::StopDownloading;
use crate::domain::download::service::download_preferences::DownloadPreferences;
use crate::domain::download::service::download_service::DownloadService;
use crate::domain::extension::interactor::get_extension_list::GetExtensionList;
use crate::domain::extension::interactor::install_extension::InstallExtension;
use crate::domain::extension::interactor::install_extension_file::InstallExtensionFile;
use crate::domain::extension::interactor::uninstall_extension::UninstallExtension;
use crate::domain::extension::interactor::update_extension::UpdateExtension;
use crate::domain::server::interactor::detect_server_port::DetectServerPort;
use crate::domain::server_listeners::ServerListeners;
use crate::domain::settings::interactor::about_server::AboutServer;
use crate::domain::settings::interactor::get_settings::GetSettings;
use crate::domain::settings::interactor::set_settings::SetSettings;
use crate::domain::settings::interactor::clear_server_cache::ClearServerCache;
use crate::domain::backup::interactor::export_backup_file::ExportBackupFile;
use crate::domain::backup::interactor::import_backup_file::ImportBackupFile;
use crate::domain::backup::interactor::validate_backup_file::ValidateBackupFile;
use crate::domain::library::interactor::get_library_statistics::GetLibraryStatistics;
use crate::domain::schedule::ani_list_status_store::AniListStatusFile;
use crate::domain::schedule::get_recent_releases::GetRecentReleases;
use crate::domain::schedule::get_release_schedule::GetReleaseSchedule;
use crate::domain::updates::interactor::update_checker::UpdateChecker;
use crate::domain::updates::service::update_check_worker::UpdateCheckWorker;
use crate::domain::updates::service::update_preferences::UpdatePreferences;
use crate::domain::source::interactor::get_filter_list::GetFilterList;
use crate::domain::source::interactor::get_latest_manga::GetLatestManga;
use crate::domain::source::interactor::get_popular_manga::GetPopularManga;
use crate::domain::source::interactor::get_search_manga::GetSearchManga;
use crate::domain::source::interactor::get_source::GetSource;
use crate::domain::source::interactor::get_source_list::GetSourceList;
use crate::domain::source::interactor::get_source_settings::GetSourceSettings;
use crate::domain::source::interactor::set_source_setting::SetSourceSetting;
use crate::domain::user::interactor::user_login_simple::UserLoginSimple;
use crate::domain::user::interactor::user_login_ui::UserLoginUI;
use crate::domain::user::interactor::user_logout::UserLogout;
use crate::domain::user::interactor::user_refresh_ui::UserRefreshUI;
use crate::domain::sync::interactor::get_sync_settings::GetSyncSettings;
use crate::domain::sync::interactor::get_sync_status::GetSyncStatus;
use crate::domain::sync::interactor::set_sync_settings::SetSyncSettings;
use crate::domain::sync::interactor::start_sync::StartSync;
use crate::domain::track::interactor::sync_track_progress::SyncTrackProgress;
use crate::domain::track::interactor::tracker_sessions::TrackerSessions;
use crate::domain::track::interactor::tracking::Tracking;
use crate::domain::track::tracker_oauth::TrackerOAuth;
use crate::domain::discord::discord_presence::DiscordPresence;
use crate::core::locale::UiText;
use crate::domain::discord::service::discord_preferences::DiscordPreferences;
use crate::domain::manga::accent::cover_accents::CoverAccents;
use crate::domain::offline::offline_chapter_store::OfflineChapterStore;
use crate::domain::offline::offline_chapters::OfflineChapters;
use crate::domain::reader::pending_progress_store::PendingProgressStore;
use crate::domain::reader::reader_progress_sync::ReaderProgressSync;
use crate::events::Hub;
use crate::state::{AppPaths, AppSettings};

pub struct DomainComponent {
    pub server_listeners: Arc<ServerListeners>,
    pub detect_server_port: DetectServerPort,
    pub user_login_ui: UserLoginUI,
    pub user_login_simple: UserLoginSimple,
    pub user_logout: UserLogout,
    pub user_refresh_ui: Arc<UserRefreshUI>,
    pub about_server: AboutServer,
    pub get_settings: GetSettings,
    pub set_settings: SetSettings,
    pub clear_server_cache: ClearServerCache,
    pub get_sync_settings: GetSyncSettings,
    pub get_sync_status: GetSyncStatus,
    pub set_sync_settings: SetSyncSettings,
    pub start_sync: StartSync,
    pub validate_backup_file: ValidateBackupFile,
    pub import_backup_file: ImportBackupFile,
    pub export_backup_file: ExportBackupFile,
    pub get_library_statistics: GetLibraryStatistics,
    pub get_release_schedule: GetReleaseSchedule,
    pub get_recent_releases: GetRecentReleases,
    pub update_preferences: Arc<UpdatePreferences>,
    pub update_checker: Arc<UpdateChecker>,
    pub update_check_worker: Arc<UpdateCheckWorker>,
    pub get_categories: GetCategories,
    pub get_manga_categories: Arc<GetMangaCategories>,
    pub get_mangas_categories: GetMangasCategories,
    pub update_mangas_categories: UpdateMangasCategories,
    pub get_mangas_chapters: Arc<GetMangasChapters>,
    pub chapter_lists: ChapterLists,
    pub get_mangas: GetMangas,
    pub get_manga_list_from_category: GetMangaListFromCategory,
    pub create_category: CreateCategory,
    pub modify_category: ModifyCategory,
    pub reorder_category: ReorderCategory,
    pub delete_category: DeleteCategory,
    pub add_manga_to_library: AddMangaToLibrary,
    pub remove_manga_from_library: RemoveMangaFromLibrary,
    pub get_library_manga: GetLibraryManga,
    pub get_library_manga_from_source: GetLibraryMangaFromSource,
    pub get_duplicate_library_manga: GetDuplicateLibraryManga,
    pub find_migration_match: FindMigrationMatch,
    pub migrate_manga: MigrateManga,
    pub get_manga: Arc<GetManga>,
    pub refresh_manga: RefreshManga,
    pub set_manga_meta_value: Arc<SetMangaMetaValue>,
    pub set_chapter_list_options: SetChapterListOptions,
    pub get_chapters: Arc<GetChapters>,
    pub get_last_read_chapter: GetLastReadChapter,
    pub refresh_chapters: Arc<RefreshChapters>,
    pub update_chapter: Arc<UpdateChapter>,
    pub tracking: Arc<Tracking>,
    pub sync_track_progress: Arc<SyncTrackProgress>,
    pub tracker_oauth: Arc<TrackerOAuth>,
    pub discord_preferences: Arc<DiscordPreferences>,
    pub discord_presence: Arc<DiscordPresence>,
    pub ui_text: Arc<UiText>,
    pub update_chapter_meta: Arc<UpdateChapterMeta>,
    pub get_chapter_pages: Arc<GetChapterPages>,
    pub update_manga_meta: UpdateMangaMeta,
    pub queue_chapter_download: QueueChapterDownload,
    pub delete_chapter_download: Arc<DeleteChapterDownload>,
    pub batch_chapter_download: BatchChapterDownload,
    pub start_downloading: StartDownloading,
    pub stop_downloading: StopDownloading,
    pub clear_download_queue: ClearDownloadQueue,
    pub stop_chapter_download: StopChapterDownload,
    pub reorder_chapter_download: ReorderChapterDownload,
    pub download_service: Arc<DownloadService>,
    pub download_preferences: Arc<DownloadPreferences>,
    pub auto_delete_downloads: Arc<AutoDeleteDownloads>,
    pub server_subscriptions: ServerSubscriptions,
    pub library_update_service: Arc<LibraryUpdateService>,
    pub update_library: UpdateLibrary,
    pub update_category: UpdateCategory,
    pub stop_update: StopUpdate,
    pub read_history: ReadHistory,
    pub get_source_list: GetSourceList,
    pub get_source: GetSource,
    pub get_popular_manga: GetPopularManga,
    pub get_latest_manga: GetLatestManga,
    pub get_search_manga: Arc<GetSearchManga>,
    pub get_filter_list: GetFilterList,
    pub get_source_settings: GetSourceSettings,
    pub set_source_setting: SetSourceSetting,
    pub get_extension_list: GetExtensionList,
    pub install_extension: InstallExtension,
    pub install_extension_file: InstallExtensionFile,
    pub update_extension: UpdateExtension,
    pub uninstall_extension: UninstallExtension,
    pub reader_progress_sync: Arc<ReaderProgressSync>,
    pub offline_chapters: Arc<OfflineChapters>,
    pub cover_accents: Arc<CoverAccents>,
}

impl DomainComponent {
    pub fn new(data: &DataComponent, settings: &AppSettings, paths: &AppPaths, events: Arc<Hub>) -> Self {
        let download_service = Arc::new(DownloadService::new(Arc::clone(&data.download_repository), Arc::clone(&events)));
        let server_listeners = Arc::new(ServerListeners::new(Arc::clone(&events)));
        let library_update_service =
            Arc::new(LibraryUpdateService::new(Arc::clone(&data.library_repository), Arc::clone(&server_listeners), Arc::clone(&events)));
        let listeners = || Arc::clone(&server_listeners);
        let user_refresh_ui =
            Arc::new(UserRefreshUI::new(Arc::clone(&data.user_repository), Arc::clone(&data.user_preferences)));
        let _ = data.user_refresh_ui.set(Arc::clone(&user_refresh_ui));
        let refresh_chapters = Arc::new(RefreshChapters::new(Arc::clone(&data.chapter_repository), listeners()));
        let get_search_manga = Arc::new(GetSearchManga::new(Arc::clone(&data.source_repository)));
        let set_manga_meta_value = Arc::new(SetMangaMetaValue::new(Arc::clone(&data.manga_repository), listeners()));
        let get_manga = Arc::new(GetManga::new(Arc::clone(&data.manga_repository)));
        let get_chapters = Arc::new(GetChapters::new(Arc::clone(&data.chapter_repository)));
        let get_mangas_chapters = Arc::new(GetMangasChapters::new(Arc::clone(&data.chapter_repository)));
        let get_manga_categories = Arc::new(GetMangaCategories::new(Arc::clone(&data.category_repository)));
        let delete_chapter_download = Arc::new(DeleteChapterDownload::new(Arc::clone(&data.chapter_repository), listeners()));
        let download_preferences = Arc::new(DownloadPreferences::new(settings));
        let update_preferences = Arc::new(UpdatePreferences::new(settings));
        let update_checker =
            Arc::new(UpdateChecker::new(Arc::clone(&update_preferences), Arc::clone(&data.external_http), paths.latest_release.clone()));
        let update_check_worker =
            Arc::new(UpdateCheckWorker::new(Arc::clone(&update_checker), Arc::clone(&events), paths.update_checked_at.clone()));
        let tracking = Arc::new(Tracking::new(Arc::clone(&data.track_repository), Arc::new(TrackerSessions::default())));
        let sync_track_progress = Arc::new(SyncTrackProgress::new(Arc::clone(&data.track_repository)));
        let ui_text = Arc::new(UiText::new(settings, paths.locales_dir.clone()));
        let tracker_oauth = Arc::new(TrackerOAuth::new(Arc::clone(&tracking), Arc::clone(&ui_text), Arc::clone(&events)));
        let discord_preferences = Arc::new(DiscordPreferences::new(settings));
        let discord_presence =
            Arc::new(DiscordPresence::new(Arc::clone(&discord_preferences), Arc::clone(&ui_text), Arc::clone(&data.external_http)));
        let auto_delete_downloads = Arc::new(AutoDeleteDownloads::new(
            Arc::clone(&download_preferences),
            Arc::clone(&get_manga),
            Arc::clone(&get_chapters),
            Arc::clone(&get_mangas_chapters),
            Arc::clone(&get_manga_categories),
            Arc::clone(&delete_chapter_download),
            paths.auto_delete_held.clone(),
        ));
        let update_chapter = Arc::new(UpdateChapter::new(
            Arc::clone(&data.chapter_repository),
            listeners(),
            Arc::clone(&auto_delete_downloads),
            Arc::clone(&sync_track_progress),
        ));
        let update_chapter_meta = Arc::new(UpdateChapterMeta::new(Arc::clone(&data.chapter_repository), listeners()));
        let get_chapter_pages = Arc::new(GetChapterPages::new(Arc::clone(&data.chapter_repository)));
        let reader_progress_sync = Arc::new(ReaderProgressSync::new(
            Arc::clone(&update_chapter),
            Arc::clone(&update_chapter_meta),
            Arc::clone(&data.ui_preferences),
            Arc::clone(&events),
            PendingProgressStore::new(paths.pending_progress.clone()),
        ));
        let cached_page = {
            let http = Arc::clone(&data.http);
            let chapters_dir = paths.chapters_dir.clone();
            Box::new(move |url: &str| Some(crate::images::cached_page(&chapters_dir, &http.server_url()?, url)))
        };
        let offline_chapters = Arc::new(OfflineChapters::new(
            Arc::new(OfflineChapterStore::new(paths.offline_chapters_dir.clone())),
            Arc::clone(&get_chapter_pages),
            cached_page,
            Arc::clone(&data.http),
            Arc::clone(&events),
        ));
        let cover_accents = {
            let http = Arc::clone(&data.http);
            let images_dir = paths.images_dir.clone();
            Arc::new(CoverAccents::new(
                paths.cover_accents.clone(),
                Box::new(move |manga| {
                    let url = manga.thumbnail_url.as_deref().filter(|u| !u.is_empty())?;
                    Some(crate::images::cached_cover(&images_dir, &http.server_url()?, url, manga.thumbnail_url_last_fetched))
                }),
                Arc::clone(&events),
            ))
        };
        Self {
            detect_server_port: DetectServerPort,
            user_login_ui: UserLoginUI::new(Arc::clone(&data.user_repository), Arc::clone(&data.user_preferences)),
            user_login_simple: UserLoginSimple::new(Arc::clone(&data.user_repository), Arc::clone(&data.user_preferences)),
            user_logout: UserLogout::new(Arc::clone(&data.user_preferences)),
            user_refresh_ui,
            about_server: AboutServer::new(Arc::clone(&data.settings_repository)),
            get_settings: GetSettings::new(Arc::clone(&data.settings_repository)),
            set_settings: SetSettings::new(Arc::clone(&data.settings_repository)),
            clear_server_cache: ClearServerCache::new(Arc::clone(&data.settings_repository)),
            get_sync_settings: GetSyncSettings::new(Arc::clone(&data.sync_repository)),
            get_sync_status: GetSyncStatus::new(Arc::clone(&data.sync_repository)),
            set_sync_settings: SetSyncSettings::new(Arc::clone(&data.sync_repository)),
            start_sync: StartSync::new(Arc::clone(&data.sync_repository)),
            validate_backup_file: ValidateBackupFile::new(Arc::clone(&data.backup_repository)),
            import_backup_file: ImportBackupFile::new(Arc::clone(&data.backup_repository)),
            export_backup_file: ExportBackupFile::new(Arc::clone(&data.backup_repository)),
            get_library_statistics: GetLibraryStatistics::new(Arc::clone(&data.library_repository)),
            get_release_schedule: GetReleaseSchedule::new(
                Arc::clone(&data.library_repository),
                Arc::new(AniListStatusFile::new(paths.anilist_statuses.clone())),
                Arc::clone(&data.external_http),
            ),
            get_recent_releases: GetRecentReleases::new(Arc::clone(&data.library_repository)),
            update_preferences,
            update_checker,
            update_check_worker,
            get_categories: GetCategories::new(Arc::clone(&data.category_repository)),
            get_manga_list_from_category: GetMangaListFromCategory::new(Arc::clone(&data.category_repository)),
            get_mangas_categories: GetMangasCategories::new(Arc::clone(&data.category_repository)),
            update_mangas_categories: UpdateMangasCategories::new(Arc::clone(&data.category_repository), listeners()),
            get_mangas: GetMangas::new(Arc::clone(&data.manga_repository)),
            chapter_lists: ChapterLists::default(),
            create_category: CreateCategory::new(Arc::clone(&data.category_repository), listeners()),
            modify_category: ModifyCategory::new(Arc::clone(&data.category_repository), listeners()),
            reorder_category: ReorderCategory::new(Arc::clone(&data.category_repository), listeners()),
            delete_category: DeleteCategory::new(Arc::clone(&data.category_repository), listeners()),
            add_manga_to_library: AddMangaToLibrary::new(Arc::clone(&data.library_repository), listeners()),
            remove_manga_from_library: RemoveMangaFromLibrary::new(Arc::clone(&data.library_repository), listeners()),
            get_library_manga: GetLibraryManga::new(Arc::clone(&data.library_repository)),
            get_library_manga_from_source: GetLibraryMangaFromSource::new(Arc::clone(&data.library_repository)),
            get_duplicate_library_manga: GetDuplicateLibraryManga::new(Arc::clone(&data.library_repository)),
            find_migration_match: FindMigrationMatch::new(Arc::clone(&get_search_manga), Arc::clone(&data.chapter_repository)),
            migrate_manga: MigrateManga::new(
                Arc::clone(&data.manga_repository),
                Arc::clone(&data.chapter_repository),
                Arc::clone(&data.category_repository),
                Arc::clone(&data.library_repository),
                Arc::clone(&data.track_repository),
                listeners(),
            ),
            refresh_manga: RefreshManga::new(Arc::clone(&data.manga_repository), listeners()),
            set_chapter_list_options: SetChapterListOptions::new(Arc::clone(&set_manga_meta_value)),
            set_manga_meta_value,
            get_last_read_chapter: GetLastReadChapter::new(Arc::clone(&data.chapter_repository)),
            tracking,
            sync_track_progress,
            tracker_oauth,
            discord_preferences,
            discord_presence,
            ui_text,
            update_manga_meta: UpdateMangaMeta::new(Arc::clone(&data.manga_repository), listeners()),
            queue_chapter_download: QueueChapterDownload::new(Arc::clone(&data.download_repository)),
            batch_chapter_download: BatchChapterDownload::new(Arc::clone(&data.download_repository)),
            start_downloading: StartDownloading::new(Arc::clone(&data.download_repository)),
            stop_downloading: StopDownloading::new(Arc::clone(&data.download_repository)),
            clear_download_queue: ClearDownloadQueue::new(Arc::clone(&data.download_repository)),
            stop_chapter_download: StopChapterDownload::new(Arc::clone(&data.download_repository)),
            reorder_chapter_download: ReorderChapterDownload::new(Arc::clone(&data.download_repository)),
            server_subscriptions: ServerSubscriptions::new(
                Arc::clone(&download_service),
                Arc::clone(&library_update_service),
                Arc::clone(&data.server_reachability),
            ),
            library_update_service,
            update_library: UpdateLibrary::new(Arc::clone(&data.updates_repository)),
            stop_update: StopUpdate::new(Arc::clone(&data.updates_repository)),
            update_category: UpdateCategory::new(Arc::clone(&data.updates_repository)),
            download_service,
            read_history: ReadHistory::new(Arc::clone(&data.chapter_repository), Arc::clone(&data.global_repository), listeners()),
            get_source_list: GetSourceList::new(Arc::clone(&data.source_repository)),
            get_source: GetSource::new(Arc::clone(&data.source_repository)),
            get_popular_manga: GetPopularManga::new(Arc::clone(&data.source_repository)),
            get_latest_manga: GetLatestManga::new(Arc::clone(&data.source_repository)),
            get_filter_list: GetFilterList::new(Arc::clone(&data.source_repository)),
            get_source_settings: GetSourceSettings::new(Arc::clone(&data.source_repository)),
            set_source_setting: SetSourceSetting::new(Arc::clone(&data.source_repository)),
            get_extension_list: GetExtensionList::new(Arc::clone(&data.extension_repository)),
            install_extension: InstallExtension::new(Arc::clone(&data.extension_repository)),
            install_extension_file: InstallExtensionFile::new(Arc::clone(&data.extension_repository)),
            update_extension: UpdateExtension::new(Arc::clone(&data.extension_repository)),
            uninstall_extension: UninstallExtension::new(Arc::clone(&data.extension_repository)),
            refresh_chapters,
            get_search_manga,
            get_manga,
            get_chapters,
            get_mangas_chapters,
            get_manga_categories,
            delete_chapter_download,
            download_preferences,
            auto_delete_downloads,
            server_listeners,
            update_chapter,
            update_chapter_meta,
            get_chapter_pages,
            reader_progress_sync,
            offline_chapters,
            cover_accents,
        }
    }
}
