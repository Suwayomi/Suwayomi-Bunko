use serde::Serialize;

pub const LOCAL_SOURCE_ID: &str = "0";

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct Source {
    pub id: String,
    pub name: String,
    pub lang: String,
    pub icon_url: String,
    pub supports_latest: bool,
    pub is_configurable: bool,
    pub is_nsfw: bool,
    pub display_name: String,
}
