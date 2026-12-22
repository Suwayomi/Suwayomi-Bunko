use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum NavigationMode {
    Disabled,
    #[default]
    LNavigation,
    KindlishNavigation,
    EdgeNavigation,
    RightAndLeftNavigation,
}
