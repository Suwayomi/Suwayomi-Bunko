use tokio::sync::watch;

use crate::core::mirror::Mirror;
use crate::state::AppSettings;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DiscordSettings {
    pub enabled: bool,
    pub incognito: bool,
    pub show_chapter: bool,
    pub show_timestamp: bool,
    pub show_cover: bool,
}

impl DiscordSettings {
    fn of(settings: &AppSettings) -> Self {
        Self {
            enabled: settings.discord_enabled,
            incognito: settings.incognito,
            show_chapter: settings.discord_show_chapter,
            show_timestamp: settings.discord_show_timestamp,
            show_cover: settings.discord_show_cover,
        }
    }
}

pub struct DiscordPreferences {
    settings: Mirror<DiscordSettings>,
}

impl DiscordPreferences {
    pub fn new(settings: &AppSettings) -> Self {
        Self { settings: Mirror::new(settings, DiscordSettings::of) }
    }

    pub fn update(&self, settings: &AppSettings) {
        self.settings.update(settings);
    }

    pub fn get(&self) -> DiscordSettings {
        self.settings.get()
    }

    pub fn subscribe(&self) -> watch::Receiver<DiscordSettings> {
        self.settings.subscribe()
    }
}
