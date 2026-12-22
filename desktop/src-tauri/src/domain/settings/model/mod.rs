pub mod about;
pub mod auth_mode;
pub mod database_type;
pub mod download_conversion;
pub mod koreader_sync_checksum_method;
pub mod koreader_sync_conflict_strategy;
pub mod set_settings_input;
pub mod settings;
pub mod sort_order;
pub mod web_ui_channel;
pub mod web_ui_flavor;
pub mod web_ui_interface;

macro_rules! server_settings {
    ($then:ident) => {
        $then! {
            auth_mode: AuthMode => named,
            #[serde(skip)] auth_password: String => same,
            auth_username: String => same,
            auto_download_ignore_re_uploads: bool => same,
            auto_download_new_chapters: bool => same,
            auto_download_new_chapters_limit: i32 => int,
            backup_interval: i32 => int,
            backup_path: String => same,
            backup_ttl: i32 => int,
            backup_time: String => same,
            #[serde(skip)] database_password: String => same,
            database_type: DatabaseType => named,
            database_url: String => same,
            database_username: String => same,
            debug_logs_enabled: bool => same,
            download_as_cbz: bool => same,
            download_conversions: Vec<DownloadConversion> => conversions,
            downloads_path: String => same,
            electron_path: String => same,
            exclude_completed: bool => same,
            exclude_entry_with_unread_chapters: bool => same,
            exclude_not_started: bool => same,
            exclude_unread_chapters: bool => same,
            extension_repos: Vec<String> => same,
            flare_solverr_as_response_fallback: bool => same,
            flare_solverr_enabled: bool => same,
            flare_solverr_session_name: String => same,
            flare_solverr_session_ttl: i32 => int,
            flare_solverr_timeout: i32 => int,
            flare_solverr_url: String => same,
            global_update_interval: f64 => same,
            initial_open_in_browser_enabled: bool => same,
            ip: String => same,
            jwt_audience: String => same,
            jwt_refresh_expiry: String => same,
            jwt_token_expiry: String => same,
            koreader_sync_checksum_method: KoreaderSyncChecksumMethod => named,
            koreader_sync_device_id: String => same,
            koreader_sync_percentage_tolerance: f64 => same,
            koreader_sync_server_url: String => same,
            koreader_sync_strategy_backward: KoreaderSyncConflictStrategy => named,
            koreader_sync_strategy_forward: KoreaderSyncConflictStrategy => named,
            #[serde(skip)] koreader_sync_userkey: String => same,
            koreader_sync_username: String => same,
            local_source_path: String => same,
            max_log_file_size: String => same,
            max_log_files: i32 => int,
            max_log_folder_size: String => same,
            max_sources_in_parallel: i32 => int,
            opds_chapter_sort_order: SortOrder => named,
            opds_enable_page_read_progress: bool => same,
            opds_items_per_page: i32 => int,
            opds_mark_as_read_on_download: bool => same,
            opds_show_only_downloaded_chapters: bool => same,
            opds_show_only_unread_chapters: bool => same,
            opds_use_binary_file_sizes: bool => same,
            port: i32 => int,
            socks_proxy_enabled: bool => same,
            socks_proxy_host: String => same,
            #[serde(skip)] socks_proxy_password: String => same,
            socks_proxy_port: String => same,
            socks_proxy_username: String => same,
            socks_proxy_version: i32 => int,
            system_tray_enabled: bool => same,
            update_mangas: bool => same,
            web_ui_channel: WebUIChannel => named,
            web_ui_flavor: WebUIFlavor => named,
            web_ui_interface: WebUIInterface => named,
            web_ui_update_check_interval: f64 => same,
        }
    };
}

pub(crate) use server_settings;
