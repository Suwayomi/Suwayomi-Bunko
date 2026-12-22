use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Proxy {
    #[default]
    NoProxy,
    HttpProxy,
    SocksProxy,
}
