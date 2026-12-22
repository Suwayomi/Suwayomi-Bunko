use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum ImageSaveTarget {
    #[default]
    Ask,
    Phone,
    Server,
}
