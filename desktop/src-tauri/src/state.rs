use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use serde::{Deserialize, Serialize};
use tokio::sync::{broadcast, RwLock};

use crate::core::budget::{CacheLimits, MAX_CACHE_MB, MIN_CACHE_MB};
use crate::core::date_handler::FORMAT_OPTIONS;
use crate::core::theme::ThemePreset;
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::download::service::download_preferences::DELETE_SLOTS;
use crate::domain::library::model::display_mode::DisplayMode;
use crate::domain::library::model::filter_state::FilterState;
use crate::domain::library::model::sort::Sort;
use crate::domain::server::model::auth::Auth;
use crate::domain::server::model::proxy::Proxy;
use crate::domain::ui::model::key_action::KeyAction;
use crate::domain::reader::model::default_reader_mode::DefaultReaderMode;
use crate::domain::reader::model::image_save_target::ImageSaveTarget;
use crate::domain::reader::model::reader_background::ReaderBackground;
use crate::domain::reader::model::tapping_invert_mode::TappingInvertMode;
use crate::domain::reader::service::reader_mode_preferences::ReaderModeValues;
use crate::domain::reader::service::reader_preferences::DEFAULT_MODE;
use crate::error::{AppError, AppResult};

pub const APP_IDENTIFIER: &str = "dev.bunko.desktop";
pub const KEYRING_SERVICE: &str = "bunko-desktop";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "snake_case")]
pub enum ThemeMode {
    #[default]
    System,
    Light,
    Dark,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum StartScreen {
    #[default]
    Library,
    #[serde(rename = "Updates")]
    History,
    Schedule,
    Sources,
    Extensions,
}

macro_rules! settings {
    ($($(@$group:ident)? $(@[$lo:expr, $hi:expr])? $(#[$meta:meta])* $name:ident: $ty:ty = $default:expr,)*) => {
        #[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
        #[specta(skip_attr = "serde")]
        #[serde(default)]
        pub struct AppSettings {
            $($(#[$meta])* pub $name: $ty,)*
        }

        impl Default for AppSettings {
            fn default() -> Self {
                Self { $($name: $default,)* }
            }
        }

        #[derive(Debug, Clone, Default, Serialize, Deserialize, specta::Type)]
        #[serde(deny_unknown_fields)]
        pub struct SettingsPatch {
            $(
                #[serde(default, deserialize_with = "present", skip_serializing_if = "Option::is_none")]
                #[specta(type = $ty, optional)]
                pub $name: Option<$ty>,
            )*
        }

        impl AppSettings {
            pub fn patched(mut self, patch: SettingsPatch) -> Self {
                $(if let Some(value) = patch.$name { self.$name = value; })*
                self.bounded()
            }

            pub fn bounded(mut self) -> Self {
                $($(self.$name = self.$name.clamp($lo, $hi);)?)*
                self.registered()
            }
        }

        impl SettingsPatch {
            pub fn groups(&self) -> SettingGroups {
                let mut groups = SettingGroups::default();
                $($(groups.$group |= self.$name.is_some();)?)*
                groups
            }
        }

        pub fn setting_bounds() -> BTreeMap<&'static str, [serde_json::Value; 2]> {
            let mut bounds = BTreeMap::new();
            $($({
                let (lo, hi): ($ty, $ty) = ($lo, $hi);
                bounds.insert(stringify!($name), [serde_json::json!(lo), serde_json::json!(hi)]);
            })?)*
            bounds
        }
    };
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct SettingGroups {
    pub connection: bool,
}

pub const MIN_GRID_SIZE: u32 = 120;
const MAX_GRID_SIZE: u32 = 320;
pub const GRID_SIZE_STEP: u32 = 20;
pub const MAX_GRID_COLUMNS: u32 = 10;
const MAX_PRELOAD_PAGES: u32 = 16;
pub const MAX_READER_THREADS: u32 = 8;
pub const MAX_DIMMER: f64 = 0.8;
const MIN_AUTO_SCROLL_SPEED: u32 = 20;
const MAX_AUTO_SCROLL_SPEED: u32 = 300;

impl AppSettings {
    pub fn cache_limits(&self) -> CacheLimits {
        CacheLimits::of(self.image_cache_limit_mb, self.chapter_cache_limit_mb)
    }

    fn registered(mut self) -> Self {
        if !FORMAT_OPTIONS.contains(&self.date_format.as_str()) {
            self.date_format = String::new();
        }
        self.key_bindings.retain(|action, _| KeyAction::parse(action).is_some());
        self
    }
}

fn present<'de, D: serde::Deserializer<'de>, T: Deserialize<'de>>(d: D) -> Result<Option<T>, D::Error> {
    T::deserialize(d).map(Some)
}

settings! {
    @connection server_url: String = "http://localhost".into(),
    @connection @[0, u16::MAX] server_port: u16 = 4567,
    @connection server_path_prefix: String = String::new(),
    @connection server_fallback_url: String = String::new(),
    @connection auth: Auth = Auth::None,
    @connection auth_username: String = String::new(),
    proxy: Proxy = Proxy::NoProxy,
    proxy_host: String = String::new(),
    @[0, u16::MAX] proxy_port: u16 = 0,

    language: String = String::new(),
    theme_mode: ThemeMode = ThemeMode::System,
    theme_light: ThemePreset = ThemePreset::Default,
    theme_dark: ThemePreset = ThemePreset::Default,
    pure_black_dark_mode: bool = false,
    color_primary: String = String::new(),
    color_secondary: String = String::new(),
    color_tertiary: String = String::new(),
    start_screen: StartScreen = StartScreen::Library,
    confirm_exit: bool = false,
    date_format: String = String::new(),
    incognito: bool = false,

    show_all_category: bool = false,
    last_used_category: i64 = 0,
    filter_downloaded: FilterState = FilterState::Ignored,
    filter_unread: FilterState = FilterState::Ignored,
    filter_completed: FilterState = FilterState::Ignored,
    filter_started: FilterState = FilterState::Ignored,
    filter_bookmarked: FilterState = FilterState::Ignored,
    sort_mode: Sort = Sort::Alphabetical,
    sort_ascending: bool = true,
    display_mode: DisplayMode = DisplayMode::CompactGrid,
    @[MIN_GRID_SIZE, MAX_GRID_SIZE] grid_size: u32 = 180,
    unread_badge: bool = true,
    download_badge: bool = false,
    language_badge: bool = false,
    show_continue_reading: bool = true,
    @[0, MAX_GRID_COLUMNS] grid_columns: u32 = 0,
    local_badge: bool = false,
    on_device_only: bool = false,
    chapter_list_defaults: ChapterListOptions = ChapterListOptions::default(),

    enabled_langs: Option<Vec<String>> = None,
    pinned_sources: Vec<String> = Vec::new(),
    global_search_pinned_only: bool = false,
    catalog_display_mode: DisplayMode = DisplayMode::CompactGrid,
    discord_enabled: bool = false,
    discord_show_chapter: bool = true,
    discord_show_timestamp: bool = true,
    discord_show_cover: bool = true,
    @[MIN_CACHE_MB, MAX_CACHE_MB] image_cache_limit_mb: u32 = 1000,
    @[MIN_CACHE_MB, MAX_CACHE_MB] chapter_cache_limit_mb: u32 = 500,
    migrate_chapters: bool = true,
    migrate_categories: bool = true,
    migrate_tracking: bool = true,
    migrate_entry_settings: bool = true,
    migrate_delete_downloads: bool = false,
    migration_sources: Option<Vec<String>> = None,
    migration_keywords: String = String::new(),
    migration_hide_unmatched: bool = false,
    migration_hide_not_newer: bool = false,
    migration_by_chapter_number: bool = false,

    @[0, DELETE_SLOTS] delete_after_reading: u32 = 0,
    delete_after_marked_read: bool = false,
    delete_bookmarked: bool = false,
    delete_excluded_categories: Vec<String> = Vec::new(),

    @[0, MAX_PRELOAD_PAGES] reader_preload: u32 = 6,
    @[1, MAX_READER_THREADS] reader_threads: u32 = 4,
    reader_keep_screen_on: bool = true,
    reader_show_page_number: bool = false,
    reader_tapping_invert_mode: TappingInvertMode = TappingInvertMode::None,
    @[0.0, MAX_DIMMER] reader_dimmer: f64 = 0.0,
    reader_background: ReaderBackground = ReaderBackground::Black,
    @[MIN_AUTO_SCROLL_SPEED, MAX_AUTO_SCROLL_SPEED] reader_auto_scroll_speed: u32 = 60,
    reader_image_save_target: ImageSaveTarget = ImageSaveTarget::Ask,
    reader_image_save_folder: String = String::new(),
    reader_modes: Vec<String> = DefaultReaderMode::names(),
    reader_mode: String = DEFAULT_MODE.into(),
    reader_mode_preferences: BTreeMap<String, ReaderModeValues> = std::collections::BTreeMap::new(),

    update_checker_enabled: bool = true,
    key_bindings: BTreeMap<String, Vec<String>> = std::collections::BTreeMap::new(),
}

#[derive(Debug, Clone)]
pub struct AppPaths {
    pub data_dir: PathBuf,
    pub config_dir: PathBuf,
    pub cache_dir: PathBuf,
    pub images_dir: PathBuf,
    pub chapters_dir: PathBuf,
    pub settings_path: PathBuf,
    pub pending_progress: PathBuf,
    pub offline_chapters_dir: PathBuf,
    pub cover_accents: PathBuf,
    pub auto_delete_held: PathBuf,
    pub update_checked_at: PathBuf,
    pub latest_release: PathBuf,
    pub anilist_statuses: PathBuf,
    pub locales_dir: PathBuf,
}

impl AppPaths {
    pub fn resolve() -> AppResult<Self> {
        let bases = crate::platform::dirs::bases()
            .ok_or_else(|| AppError::Platform("Could not resolve the user's data folders".to_owned()))?;
        let paths = Self::layout(&bases.data, &bases.config, &bases.cache);
        paths.ensure_directories()?;
        Ok(paths)
    }

    fn layout(data_home: &Path, config_home: &Path, cache_home: &Path) -> Self {
        let data_dir = data_home.join(APP_IDENTIFIER);
        let config_dir = config_home.join(APP_IDENTIFIER);
        let cache_dir = cache_home.join(APP_IDENTIFIER);
        Self {
            images_dir: cache_dir.join("images"),
            chapters_dir: cache_dir.join("chapter_cache"),
            settings_path: config_dir.join("settings.json"),
            pending_progress: data_dir.join("pending_progress"),
            offline_chapters_dir: data_dir.join("offline_chapters"),
            cover_accents: data_dir.join("cover_accents"),
            auto_delete_held: data_dir.join("auto_delete_held"),
            update_checked_at: data_dir.join("update_checked_at"),
            latest_release: cache_dir.join("latest_release"),
            anilist_statuses: data_dir.join("anilist_statuses"),
            locales_dir: config_dir.join("locales"),
            data_dir,
            config_dir,
            cache_dir,
        }
    }

    #[cfg(test)]
    pub fn under(root: &Path) -> Self {
        Self::layout(&root.join("data"), &root.join("config"), &root.join("cache"))
    }

    fn ensure_directories(&self) -> AppResult<()> {
        for dir in [&self.data_dir, &self.config_dir, &self.cache_dir, &self.images_dir, &self.chapters_dir] {
            std::fs::create_dir_all(dir)?;
        }
        for dir in [&self.data_dir, &self.config_dir, &self.cache_dir] {
            crate::platform::os::restrict_dir_to_owner(dir);
        }
        Ok(())
    }
}

pub struct AppState {
    pub paths: AppPaths,
    pub settings: RwLock<AppSettings>,
    pub events: Arc<crate::events::Hub>,
    pub shutdown_tx: broadcast::Sender<()>,
}

impl AppState {
    pub fn new(paths: AppPaths, initial_settings: AppSettings) -> Self {
        let (shutdown_tx, _) = broadcast::channel(16);
        Self {
            paths,
            settings: RwLock::new(initial_settings),
            events: Arc::new(crate::events::Hub::default()),
            shutdown_tx,
        }
    }

    pub fn subscribe_shutdown(&self) -> broadcast::Receiver<()> {
        self.shutdown_tx.subscribe()
    }

    pub fn trigger_shutdown(&self) {
        let _ = self.shutdown_tx.send(());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn defaults_are_inside_their_bounds_and_the_grid_step_meets_them() {
        assert_eq!(AppSettings::default().bounded(), AppSettings::default());
        let size = AppSettings::default().grid_size;
        for edge in [MAX_GRID_SIZE, size] {
            assert_eq!((edge - MIN_GRID_SIZE) % GRID_SIZE_STEP, 0);
        }
    }

    #[test]
    fn a_patch_is_clamped_to_the_bounds() {
        let patch: SettingsPatch = serde_json::from_str(
            r#"{"grid_size":4000,"grid_columns":99,"reader_threads":0,"reader_dimmer":-1.5,"reader_auto_scroll_speed":1,"delete_after_reading":9}"#,
        )
        .unwrap();
        let next = AppSettings::default().patched(patch);
        assert_eq!(next.grid_size, MAX_GRID_SIZE);
        assert_eq!(next.grid_columns, MAX_GRID_COLUMNS);
        assert_eq!(next.reader_threads, 1);
        assert_eq!(next.reader_dimmer, 0.0);
        assert_eq!(next.reader_auto_scroll_speed, MIN_AUTO_SCROLL_SPEED);
        assert_eq!(next.delete_after_reading, DELETE_SLOTS);
    }

    #[test]
    fn unregistered_date_formats_and_key_actions_are_dropped() {
        let patch: SettingsPatch = serde_json::from_str(
            r#"{"date_format":"yyyy/MM","key_bindings":{"refresh":["F6"],"reader.menu":["M"],"no.such.action":["Ctrl+Q"]}}"#,
        )
        .unwrap();
        let next = AppSettings::default().patched(patch);
        assert_eq!(next.date_format, "");
        assert_eq!(next.key_bindings.keys().collect::<Vec<_>>(), ["reader.menu", "refresh"]);
        let kept: SettingsPatch = serde_json::from_str(r#"{"date_format":"dd/MM/yy"}"#).unwrap();
        assert_eq!(AppSettings::default().patched(kept).date_format, "dd/MM/yy");
    }

    #[test]
    fn connection_fields_are_one_group() {
        assert_eq!(SettingsPatch::default().groups(), SettingGroups::default());
        let proxy = SettingsPatch { proxy_port: Some(8080), grid_size: Some(200), ..SettingsPatch::default() };
        assert!(!proxy.groups().connection);
        for patch in [
            SettingsPatch { server_url: Some("http://nas".into()), ..SettingsPatch::default() },
            SettingsPatch { server_port: Some(4568), ..SettingsPatch::default() },
            SettingsPatch { server_path_prefix: Some("manga".into()), ..SettingsPatch::default() },
            SettingsPatch { server_fallback_url: Some("http://vpn".into()), ..SettingsPatch::default() },
            SettingsPatch { auth: Some(Auth::Basic), ..SettingsPatch::default() },
            SettingsPatch { auth_username: Some("me".into()), ..SettingsPatch::default() },
        ] {
            assert!(patch.groups().connection);
        }
    }

    #[test]
    fn bounds_are_exported_as_plain_numbers() {
        let bounds = serde_json::to_string(&setting_bounds()).unwrap();
        assert!(bounds.contains(r#""grid_size":[120,320]"#), "{bounds}");
        assert!(bounds.contains(r#""reader_dimmer":[0.0,0.8]"#), "{bounds}");
        assert!(bounds.contains(r#""server_port":[0,65535]"#), "{bounds}");
    }
}
