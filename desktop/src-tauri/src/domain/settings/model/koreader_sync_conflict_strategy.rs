use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum KoreaderSyncConflictStrategy {
    Prompt,
    KeepLocal,
    KeepRemote,
    Disabled,
    #[default]
    #[serde(rename = "UNKNOWN__", other)]
    Unknown,
}
