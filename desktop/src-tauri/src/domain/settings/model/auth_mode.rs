use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum AuthMode {
    None,
    BasicAuth,
    SimpleLogin,
    UiLogin,
    #[default]
    #[serde(rename = "UNKNOWN__", other)]
    Unknown,
}
