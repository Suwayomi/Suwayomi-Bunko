use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
pub struct Extension {
    pub name: String,
    pub pkg_name: String,
    pub version_name: String,
    pub version_code: i32,
    pub lang: String,
    pub icon_url: String,
    pub installed: bool,
    pub has_update: bool,
    pub obsolete: bool,
    pub is_nsfw: bool,
}
