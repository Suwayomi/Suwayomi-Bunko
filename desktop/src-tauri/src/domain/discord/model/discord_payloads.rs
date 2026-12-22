use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Deserialize, specta::Type)]
pub struct ReadingActivity {
    pub manga_id: i64,
    pub manga_title: String,
    pub chapter_name: String,
    pub chapter_number: f32,
    pub started_at: i64,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Activity {
    #[serde(rename = "type")]
    pub kind: u8,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub details: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub state: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub status_display_type: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub timestamps: Option<Timestamps>,
    pub assets: Assets,
}

impl Activity {
    pub const TYPE_WATCHING: u8 = 3;
    pub const DISPLAY_DETAILS: u8 = 2;
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Timestamps {
    pub start: i64,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Assets {
    pub large_image: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub large_text: Option<String>,
}
