use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
pub struct SyncSettings {
    pub enabled: bool,
    pub host: String,
    pub api_key_set: bool,
    pub interval_minutes: u32,
    pub manga: bool,
    pub chapters: bool,
    pub categories: bool,
    pub history: bool,
    pub tracking: bool,
}

#[derive(Debug, Clone, Default, Deserialize, specta::Type)]
#[serde(default, deny_unknown_fields)]
pub struct SyncSettingsChange {
    #[specta(optional)]
    pub enabled: Option<bool>,
    #[specta(optional)]
    pub host: Option<String>,
    #[specta(optional)]
    pub api_key: Option<String>,
    #[specta(optional)]
    pub interval_minutes: Option<u32>,
    #[specta(optional)]
    pub manga: Option<bool>,
    #[specta(optional)]
    pub chapters: Option<bool>,
    #[specta(optional)]
    pub categories: Option<bool>,
    #[specta(optional)]
    pub history: Option<bool>,
    #[specta(optional)]
    pub tracking: Option<bool>,
}
