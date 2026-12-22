use std::collections::BTreeSet;

use serde::{Deserialize, Serialize};

use crate::domain::library::model::filter_state::FilterState;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
#[serde(rename_all = "camelCase", default)]
pub struct ChapterListOptions {
    pub unread: FilterState,
    pub downloaded: FilterState,
    pub bookmarked: FilterState,
    pub excluded_scanlators: BTreeSet<String>,
    pub sort: ChapterSort,
    pub descending: bool,
    pub display: ChapterDisplay,
}

impl Default for ChapterListOptions {
    fn default() -> Self {
        Self {
            unread: FilterState::Ignored,
            downloaded: FilterState::Ignored,
            bookmarked: FilterState::Ignored,
            excluded_scanlators: BTreeSet::new(),
            sort: ChapterSort::Source,
            descending: true,
            display: ChapterDisplay::Name,
        }
    }
}

impl ChapterListOptions {
    pub fn as_default(&self) -> Self {
        Self {
            unread: self.unread,
            downloaded: self.downloaded,
            bookmarked: self.bookmarked,
            excluded_scanlators: BTreeSet::new(),
            sort: self.sort,
            descending: self.descending,
            display: self.display,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ChapterSort {
    #[default]
    Source,
    Number,
    UploadDate,
    Alphabetical,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ChapterDisplay {
    #[default]
    Name,
    Number,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_and_writes_what_the_android_client_stores() {
        let stored = r#"{"unread":"INCLUDED","excludedScanlators":["Group A"],"sort":"NUMBER","descending":false}"#;
        let full = r#"{"unread":"INCLUDED","downloaded":"IGNORED","bookmarked":"IGNORED","excludedScanlators":["Group A"],"sort":"NUMBER","descending":false,"display":"NAME"}"#;
        let options: ChapterListOptions = serde_json::from_str(stored).unwrap();
        assert_eq!(options.unread, FilterState::Included);
        assert_eq!(options.sort, ChapterSort::Number);
        assert!(!options.descending);
        assert_eq!(options.display, ChapterDisplay::Name);
        assert_eq!(serde_json::to_string(&options).unwrap(), full);
        assert_eq!(serde_json::from_str::<ChapterListOptions>(full).unwrap(), options);
        let newer: ChapterListOptions = serde_json::from_str(r#"{"unknownField":1}"#).unwrap();
        assert_eq!(newer, ChapterListOptions::default());
    }
}
