use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum FilterState {
    #[default]
    Ignored,
    Included,
    Excluded,
}

impl FilterState {
    pub fn matches(self, value: bool) -> bool {
        match self {
            Self::Ignored => true,
            Self::Included => value,
            Self::Excluded => !value,
        }
    }
}
