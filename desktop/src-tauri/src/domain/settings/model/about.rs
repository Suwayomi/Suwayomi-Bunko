use serde::Serialize;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct About {
    pub name: String,
    pub version: String,
    pub build_type: String,
    pub build_time: i64,
}
