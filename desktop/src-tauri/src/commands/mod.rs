pub mod about;
pub mod app;
pub mod discord;
pub mod downloads;
pub mod extensions;
pub mod history;
pub mod library;
pub mod locale;
pub mod manga;
pub mod migration;
pub mod offline;
pub mod reader;
pub mod schedule;
pub mod settings_advanced;
pub mod settings_backup;
pub mod settings_server;
pub mod settings_sync;
pub mod sources;
pub mod tracking;

use tauri::ipc::Invoke;
use tauri::Runtime;

use crate::error::AppError;
use crate::domain::category::model::category::Category;
use crate::domain::manga::model::manga::MangaMeta;
use crate::domain::reader::model::default_reader_mode::DefaultReaderMode;
use crate::domain::ui::model::key_action::KeyAction;
use crate::state::AppSettings;

pub const MAIN: &str = "main";

pub fn bindings() -> tauri_specta::Builder<tauri::Wry> {
    tauri_specta::Builder::new()
        .typ::<crate::error::ErrorPayload>()
        .constant("DEFAULT_SETTINGS", AppSettings::default())
        .constant("SETTING_BOUNDS", crate::state::setting_bounds())
        .constant("CACHE_LIMITS_MB", crate::core::budget::CACHE_LIMITS_MB)
        .constant("GRID_SIZE_STEP", crate::state::GRID_SIZE_STEP)
        .constant("SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS", crate::core::axiom::SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS)
        .constant("SUWAYOMI_PORTS", crate::core::axiom::SUWAYOMI_PORTS)
        .constant("SUWAYOMI_SOURCES_IN_PARALLEL", crate::core::axiom::SUWAYOMI_SOURCES_IN_PARALLEL)
        .constant("SUWAYOMI_COUNTS", crate::core::axiom::SUWAYOMI_COUNTS)
        .constant("DATE_FORMAT_OPTIONS", crate::core::date_handler::FORMAT_OPTIONS)
        .constant("THEME_PRESETS", crate::core::theme::ThemePreset::ALL)
        .constant("DEFAULT_READER_MODE", MangaMeta::DEFAULT_READER_MODE)
        .constant("DEFAULT_CATEGORY_ID", Category::DEFAULT_ID)
        .constant("LOCAL_SOURCE_ID", crate::domain::source::model::source::LOCAL_SOURCE_ID)
        .constant("READ_HISTORY_PAGE_SIZE", crate::domain::history::read_history::ReadHistory::PAGE_SIZE)
        .constant("DAY_MS", crate::domain::schedule::release_activity::DAY_MS)
        .constant("QUIET_AFTER_MS", crate::domain::schedule::release_activity::QUIET_AFTER_MS)
        .constant("OFFLINE_FALLBACK_MS", crate::core::time::millis(reader::OFFLINE_FALLBACK))
        .constant("IMAGE_SCHEME", crate::images::SCHEME)
        .constant("IMAGE_EXTERNAL_PATH", crate::images::EXTERNAL_PATH)
        .constant("IMAGE_FRESH_PARAM", crate::images::FRESH)
        .constant("IMAGE_BOX_PARAM", crate::images::BOX)
        .constant("IMAGE_FIT_PARAM", crate::images::FIT)
        .constant("IMAGE_CONNECTION_HEADER", crate::images::CONNECTION_HEADER)
        .typ::<DefaultReaderMode>()
        .typ::<KeyAction>()
        .events(crate::events::collect())
        .commands(tauri_specta::collect_commands![
            about::about_app,
            about::check_for_updates,
            app::color_presets,
            app::color_shades,
            app::custom_theme_tokens,
            app::exit_app,
            app::get_state,
            app::leave_fullscreen,
            app::open_url,
            app::reveal_log,
            app::toggle_fullscreen,
            app::update_settings,
            discord::set_discord_foreground,
            discord::set_discord_reading,
            discord::start_discord_presence,
            downloads::batch_chapter_download,
            downloads::clear_download_queue,
            downloads::delete_chapter_downloads,
            downloads::reorder_chapter_download,
            downloads::restart_downloader,
            downloads::start_downloading,
            downloads::stop_chapter_download,
            downloads::stop_downloading,
            extensions::get_extension_list,
            extensions::install_extension,
            extensions::install_extension_file,
            extensions::uninstall_extension,
            extensions::update_extension,
            history::clear_history,
            history::history_cleared_at,
            history::read_history_page,
            history::remove_from_history,
            library::create_category,
            library::delete_category,
            library::get_categories,
            library::get_category_manga,
            library::get_last_read_chapter,
            library::get_library_statistics,
            library::modify_category,
            library::reorder_category,
            library::restart_library_updates,
            library::update_category,
            library::update_library,
            library::stop_update,
            locale::language_strings,
            locale::languages,
            locale::system_language,
            locale::ui_language,
            manga::add_manga_to_library,
            manga::chapter_list_view,
            manga::get_chapters,
            manga::get_cover_accent,
            manga::get_manga,
            manga::get_manga_categories,
            manga::precache_cover_accents,
            manga::record_cover_accent,
            manga::refresh_chapters,
            manga::refresh_manga,
            manga::remove_manga_from_library,
            manga::set_chapter_list_options,
            manga::set_manga_categories,
            manga::get_mangas_categories,
            manga::get_mangas,
            manga::get_mangas_chapters,
            manga::update_chapters,
            migration::find_migration_match,
            migration::get_duplicate_library_manga,
            migration::get_library_manga,
            migration::get_library_manga_from_source,
            migration::migrate_manga,
            offline::offline_chapter_entries,
            offline::offline_manga_ids,
            offline::offline_series,
            offline::remove_all_offline,
            offline::remove_offline,
            offline::save_offline,
            reader::get_chapter_pages,
            reader::get_reader_chapters,
            reader::image_save_folder,
            reader::progress_last_page_read,
            reader::progress_mark_read,
            reader::progress_page_offset,
            reader::queue_chapter_download,
            reader::queued_progress,
            reader::reader_closed,
            reader::reader_mode_settings,
            reader::reader_neighbours,
            reader::save_page,
            reader::cancel_image,
            reader::set_keep_screen_on,
            reader::set_manga_reader_mode,
            reader::set_reader_chapter,
            reader::sync_status,
            schedule::get_recent_releases,
            schedule::get_release_schedule,
            settings_advanced::cache_sizes,
            settings_advanced::clear_chapter_cache,
            settings_advanced::clear_image_cache,
            settings_advanced::clear_server_cache,
            settings_backup::discard_backup,
            settings_backup::export_backup,
            settings_backup::restore_backup,
            settings_backup::save_backup,
            settings_backup::validate_backup,
            settings_server::account_state,
            settings_server::check_connection,
            settings_server::check_server_address,
            settings_server::get_server_settings,
            settings_server::save_connection,
            settings_server::set_server_settings,
            settings_server::sign_in,
            settings_server::sign_out,
            settings_sync::get_sync_settings,
            settings_sync::get_sync_status,
            settings_sync::set_sync_settings,
            settings_sync::start_sync,
            sources::get_filter_list,
            sources::get_latest_manga,
            sources::get_popular_manga,
            sources::get_search_manga,
            sources::get_source,
            sources::get_source_list,
            sources::get_source_settings,
            sources::set_source_setting,
            tracking::begin_tracker_oauth,
            tracking::bind_track,
            tracking::get_track_records,
            tracking::get_trackers,
            tracking::login_tracker_credentials,
            tracking::logout_tracker,
            tracking::search_tracker,
            tracking::unbind_track,
            tracking::update_track,
        ])
}

pub(crate) fn main_only<R: Runtime>(
    handler: impl Fn(Invoke<R>) -> bool + Send + Sync + 'static,
) -> impl Fn(Invoke<R>) -> bool + Send + Sync + 'static {
    move |invoke| {
        let webview = invoke.message.webview();
        if webview.label() == MAIN {
            return handler(invoke);
        }
        invoke.resolver.reject(AppError::Validation(format!(
            "Window '{}' is not permitted to invoke commands",
            webview.label()
        )));
        true
    }
}

#[cfg(test)]
mod bindings_tests {
    use std::path::Path;

    #[test]
    fn typescript_bindings_are_current() {
        let committed = Path::new(env!("CARGO_MANIFEST_DIR")).join("../src/api/bindings.ts");
        let fresh = std::env::temp_dir().join(format!("bunko-bindings-{}.ts", std::process::id()));
        let exporter = specta_typescript::Typescript::default()
            .header("// Generated from the Rust commands and events. Regenerate: BUNKO_WRITE_BINDINGS=1 cargo test --lib bindings");
        let exported = super::bindings().dangerously_cast_bigints_to_number().disable_serde_phases().export(exporter, &fresh);
        assert!(exported.is_ok(), "{exported:?}");
        let fresh_text = std::fs::read_to_string(&fresh).unwrap_or_default();
        let _ = std::fs::remove_file(&fresh);
        if std::env::var_os("BUNKO_WRITE_BINDINGS").is_some() {
            assert!(std::fs::write(&committed, &fresh_text).is_ok());
        }
        let current = std::fs::read_to_string(&committed).unwrap_or_default();
        assert!(
            current == fresh_text,
            "src/api/bindings.ts is stale; run BUNKO_WRITE_BINDINGS=1 cargo test --lib bindings"
        );
    }

    #[test]
    fn theme_css_bindings_are_current() {
        let committed = Path::new(env!("CARGO_MANIFEST_DIR")).join("../src/styles/theme-tokens.css");
        let fresh = crate::core::theme::css();
        if std::env::var_os("BUNKO_WRITE_BINDINGS").is_some() {
            assert!(std::fs::write(&committed, &fresh).is_ok());
        }
        let current = std::fs::read_to_string(&committed).unwrap_or_default();
        assert!(
            current == fresh,
            "src/styles/theme-tokens.css is stale; run BUNKO_WRITE_BINDINGS=1 cargo test --lib bindings"
        );
    }
}
