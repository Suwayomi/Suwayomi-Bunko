use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum DisplayMode {
    #[default]
    CompactGrid,
    ComfortableGrid,
    CoverOnlyGrid,
    List,
}
