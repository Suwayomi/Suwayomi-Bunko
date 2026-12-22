use std::path::{Path, PathBuf};

use serde::Deserialize;

use crate::core::files::write_private;
use crate::core::theme::ThemePreset;
use crate::error::AppResult;
use crate::state::AppSettings;

pub fn load(path: &Path) -> AppSettings {
    let raw = match std::fs::read(path) {
        Ok(raw) => raw,
        Err(err) if err.kind() == std::io::ErrorKind::NotFound => return AppSettings::default(),
        Err(err) => {
            tracing::warn!("Could not read {}: {err}; using defaults", path.display());
            return AppSettings::default();
        }
    };
    let stored = serde_json::from_slice::<serde_json::Value>(&raw).map(migrate);
    let whole = stored.as_ref().map_err(ToString::to_string).and_then(|value| AppSettings::deserialize(value).map_err(|err| err.to_string()));
    let err = match whole {
        Ok(settings) => return settings.bounded(),
        Err(err) => err,
    };
    let kept = path.with_extension("json.bad");
    match stored.ok().as_ref().and_then(readable) {
        Some(settings) => {
            tracing::warn!("{} has an unreadable value ({err}); copied to {} and using the rest", path.display(), kept.display());
            let _ = std::fs::copy(path, kept);
            settings.bounded()
        }
        None => {
            tracing::warn!("{} is unreadable ({err}); kept as {} and using defaults", path.display(), kept.display());
            let _ = std::fs::rename(path, kept);
            AppSettings::default()
        }
    }
}

fn readable(stored: &serde_json::Value) -> Option<AppSettings> {
    let mut kept = serde_json::to_value(AppSettings::default()).ok()?;
    for (key, value) in stored.as_object()? {
        let mut with_key = kept.clone();
        with_key.as_object_mut()?.insert(key.clone(), value.clone());
        if AppSettings::deserialize(&with_key).is_ok() {
            kept = with_key;
        }
    }
    serde_json::from_value(kept).ok()
}

const UPPERCASED: [&str; 9] = [
    "auth",
    "sort_mode",
    "filter_downloaded",
    "filter_unread",
    "filter_completed",
    "filter_started",
    "filter_bookmarked",
    "proxy",
    "display_mode",
];

const THEMES: [&str; 2] = ["theme_light", "theme_dark"];

fn migrate(mut value: serde_json::Value) -> serde_json::Value {
    let Some(settings) = value.as_object_mut() else {
        return value;
    };
    for key in UPPERCASED {
        let Some(old) = settings.get(key).and_then(|v| v.as_str()).filter(|v| v.chars().any(|c| c.is_ascii_lowercase())) else {
            continue;
        };
        let new = match (key, old) {
            ("proxy", "none") => "NO_PROXY".to_owned(),
            ("proxy", other) => format!("{}_PROXY", other.to_ascii_uppercase()),
            ("display_mode", other) => other.split('_').map(capitalized).collect(),
            (_, other) => other.to_ascii_uppercase(),
        };
        settings.insert(key.to_owned(), serde_json::Value::String(new));
    }
    let start_screen = settings.get("start_screen").and_then(|v| v.as_str()).and_then(|old| match old {
        "library" => Some("Library"),
        "history" => Some("Updates"),
        "schedule" => Some("Schedule"),
        "browse" => Some("Sources"),
        _ => None,
    });
    if let Some(new) = start_screen {
        settings.insert("start_screen".to_owned(), serde_json::Value::String(new.to_owned()));
    }
    for key in THEMES {
        if settings.get(key).is_some_and(|v| v.as_str().and_then(ThemePreset::parse).is_none()) {
            settings.remove(key);
        }
    }
    if let Some(chosen) = settings.get("theme_dark").or_else(|| settings.get("theme_light")).cloned() {
        for key in THEMES {
            settings.insert(key.to_owned(), chosen.clone());
        }
    }
    value
}

fn capitalized(word: &str) -> String {
    let mut chars = word.chars();
    chars.next().map(|first| first.to_ascii_uppercase().to_string() + chars.as_str()).unwrap_or_default()
}

pub async fn save(path: PathBuf, settings: &AppSettings) -> AppResult<()> {
    let bytes = serde_json::to_vec_pretty(settings)?;
    crate::core::blocking::blocking_result(move || write_private(&path, &bytes)).await
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn unknown_and_missing_keys_fall_back_to_defaults() {
        let dir = crate::core::files::TestDir::new("prefs");
        let path = dir.join("settings.json");
        std::fs::write(&path, br#"{"server_url":"http://nas","gone_key":1}"#).unwrap();
        let settings = load(&path);
        assert_eq!(settings.server_url, "http://nas");
        assert_eq!(settings.server_port, AppSettings::default().server_port);

        std::fs::write(&path, b"{not json").unwrap();
        assert_eq!(load(&path), AppSettings::default());
        assert!(dir.join("settings.json.bad").exists());

        std::fs::write(&path, br#"{"auth":"ui","proxy":"socks","display_mode":"cover_only_grid","sort_mode":"date_added","filter_unread":"included"}"#).unwrap();
        let migrated = load(&path);
        assert_eq!(migrated.auth, crate::domain::server::model::auth::Auth::Ui);
        assert_eq!(migrated.proxy, crate::domain::server::model::proxy::Proxy::SocksProxy);
        assert_eq!(migrated.display_mode, crate::domain::library::model::display_mode::DisplayMode::CoverOnlyGrid);
        assert_eq!(migrated.sort_mode, crate::domain::library::model::sort::Sort::DateAdded);
        assert_eq!(migrated.filter_unread, crate::domain::library::model::filter_state::FilterState::Included);

        for (old, new) in [("history", crate::state::StartScreen::History), ("browse", crate::state::StartScreen::Sources)] {
            std::fs::write(&path, format!(r#"{{"start_screen":"{old}"}}"#)).unwrap();
            assert_eq!(load(&path).start_screen, new);
        }

        std::fs::write(&path, br#"{"theme_light":"washi","theme_dark":"sakura","server_url":"http://nas"}"#).unwrap();
        let themed = load(&path);
        assert_eq!((themed.theme_light, themed.theme_dark), (ThemePreset::Washi, ThemePreset::Washi));
        assert_eq!(themed.server_url, "http://nas");

        std::fs::write(&path, br#"{"theme_light":"yozakura","theme_dark":"default"}"#).unwrap();
        let aligned = load(&path);
        assert_eq!((aligned.theme_light, aligned.theme_dark), (ThemePreset::Default, ThemePreset::Default));

        std::fs::write(&path, br#"{"grid_size":20,"grid_columns":40,"reader_dimmer":3.0}"#).unwrap();
        let clamped = load(&path);
        assert_eq!(clamped.grid_size, crate::state::MIN_GRID_SIZE);
        assert_eq!(clamped.grid_columns, crate::state::MAX_GRID_COLUMNS);
        assert_eq!(clamped.reader_dimmer, crate::state::MAX_DIMMER);

        save(path.clone(), &settings).await.unwrap();
        assert_eq!(load(&path), settings);
    }

    #[test]
    fn one_unreadable_value_loses_only_itself() {
        let dir = crate::core::files::TestDir::new("prefs-bad-value");
        let path = dir.join("settings.json");
        let stored = br#"{"server_url":"http://nas","server_port":70000,"auth":"FROM_A_NEWER_BUILD","grid_columns":"many","proxy":"SOCKS_PROXY","proxy_port":1080}"#;
        std::fs::write(&path, stored).unwrap();
        let settings = load(&path);
        let defaults = AppSettings::default();
        assert_eq!(settings.server_url, "http://nas");
        assert_eq!(settings.proxy, crate::domain::server::model::proxy::Proxy::SocksProxy);
        assert_eq!(settings.proxy_port, 1080);
        assert_eq!((settings.server_port, settings.auth, settings.grid_columns), (defaults.server_port, defaults.auth, defaults.grid_columns));
        assert_eq!(std::fs::read(dir.join("settings.json.bad")).unwrap(), stored);
        assert_eq!(std::fs::read(&path).unwrap(), stored);

        std::fs::write(&path, b"[1]").unwrap();
        assert_eq!(load(&path), defaults);
        assert!(!path.exists());
    }
}
