use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum ImageScale {
    #[default]
    FitScreen,
    Stretch,
    FitWidth,
    FitHeight,
    OriginalSize,
    SmartFit,
}
