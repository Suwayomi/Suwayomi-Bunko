use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
#[serde(tag = "type")]
pub enum SourceFilter {
    Checkbox { position: i32, name: String, default: bool, value: bool },
    Header { position: i32, name: String },
    Separator { position: i32, name: String },
    Group { position: i32, name: String, value: Vec<SourceFilter> },
    Select { position: i32, name: String, values: Vec<String>, default: i32, value: i32 },
    Sort { position: i32, name: String, values: Vec<String>, default: Option<SelectionChange>, value: Option<SelectionChange> },
    Text { position: i32, name: String, default: String, value: String },
    TriState { position: i32, name: String, default: TriStateValue, value: TriStateValue },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
pub struct SelectionChange {
    pub ascending: bool,
    pub index: i32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum TriStateValue {
    #[default]
    Ignore,
    Include,
    Exclude,
}
