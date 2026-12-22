use serde::Serialize;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum RestoreState {
    Idle,
    Success,
    Failure,
    RestoringCategories,
    RestoringManga,
    RestoringMeta,
    RestoringSettings,
    Unknown,
}

impl RestoreState {
    pub fn is_finished(self) -> bool {
        matches!(self, Self::Success | Self::Failure)
    }

    pub fn is_known_progress(self) -> bool {
        !matches!(self, Self::Idle | Self::Unknown)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
pub struct RestoreStatus {
    pub state: RestoreState,
    pub completed: i32,
    pub total: i32,
}

impl RestoreStatus {
    pub const UNKNOWN: Self = Self { state: RestoreState::Unknown, completed: 0, total: 0 };
}
