use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default, specta::Type)]
pub enum Direction {
    #[default]
    Down,
    Left,
    Right,
    Up,
}
