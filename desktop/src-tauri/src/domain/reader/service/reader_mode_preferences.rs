use serde::{Deserialize, Serialize};

use crate::domain::reader::model::default_reader_mode::DefaultReaderMode;
use crate::domain::reader::model::direction::Direction;
use crate::domain::reader::model::image_scale::ImageScale;
use crate::domain::reader::model::navigation_mode::NavigationMode;

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize, specta::Type)]
#[serde(default)]
pub struct ReaderModeValues {
    pub default: Option<bool>,
    pub continuous: Option<bool>,
    pub direction: Option<Direction>,
    pub padding: Option<i32>,
    pub image_scale: Option<ImageScale>,
    pub fit_size: Option<bool>,
    pub max_size: Option<i32>,
    pub navigation: Option<NavigationMode>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct ReaderModeSettings {
    pub mode: String,
    pub default: bool,
    pub continuous: bool,
    pub direction: Direction,
    pub padding: i32,
    pub image_scale: ImageScale,
    pub fit_size: bool,
    pub max_size: i32,
    pub navigation_mode: NavigationMode,
}

const SIDEWAYS_STRIP_MAX_SIZE: i32 = 500;
const DOWNWARD_STRIP_MAX_SIZE: i32 = 700;

pub struct ReaderModePreferences<'a> {
    mode: &'a str,
    values: Option<&'a ReaderModeValues>,
    default_mode: Option<DefaultReaderMode>,
}

impl<'a> ReaderModePreferences<'a> {
    pub fn new(mode: &'a str, values: Option<&'a ReaderModeValues>) -> Self {
        Self { mode, values, default_mode: DefaultReaderMode::parse(mode) }
    }

    fn stored<T: Copy>(&self, pick: impl FnOnce(&ReaderModeValues) -> Option<T>) -> Option<T> {
        self.values.and_then(pick)
    }

    pub fn default(&self) -> bool {
        self.stored(|v| v.default).unwrap_or_else(|| self.default_mode.is_some())
    }

    pub fn continuous(&self) -> bool {
        self.stored(|v| v.continuous).unwrap_or_else(|| self.default_mode.is_some_and(DefaultReaderMode::continuous))
    }

    pub fn direction(&self) -> Direction {
        self.stored(|v| v.direction).unwrap_or_else(|| self.default_mode.map_or(Direction::Down, DefaultReaderMode::direction))
    }

    pub fn padding(&self) -> i32 {
        self.stored(|v| v.padding).unwrap_or_else(|| self.default_mode.map_or(0, DefaultReaderMode::padding))
    }

    pub fn image_scale(&self) -> ImageScale {
        self.stored(|v| v.image_scale).unwrap_or_else(|| self.default_mode.map_or(ImageScale::FitScreen, DefaultReaderMode::image_scale))
    }

    fn fit_size(&self) -> bool {
        self.stored(|v| v.fit_size).unwrap_or(false)
    }

    fn max_size(&self) -> i32 {
        self.stored(|v| v.max_size).unwrap_or_else(|| match self.default_mode {
            Some(mode) if mode.continuous() => match mode.direction() {
                Direction::Left | Direction::Right => SIDEWAYS_STRIP_MAX_SIZE,
                Direction::Down | Direction::Up => DOWNWARD_STRIP_MAX_SIZE,
            },
            _ => 0,
        })
    }

    pub fn navigation_mode(&self) -> NavigationMode {
        self.stored(|v| v.navigation).unwrap_or_else(|| self.default_mode.map_or(NavigationMode::LNavigation, DefaultReaderMode::navigation_mode))
    }

    pub fn settings(&self) -> ReaderModeSettings {
        ReaderModeSettings {
            mode: self.mode.to_owned(),
            default: self.default(),
            continuous: self.continuous(),
            direction: self.direction(),
            padding: self.padding(),
            image_scale: self.image_scale(),
            fit_size: self.fit_size(),
            max_size: self.max_size(),
            navigation_mode: self.navigation_mode(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn built_in_modes_take_their_defaults_and_stored_values_win() {
        let rtl = ReaderModePreferences::new("RTL", None).settings();
        assert!(!rtl.continuous && rtl.direction == Direction::Left);
        assert_eq!(rtl.navigation_mode, NavigationMode::RightAndLeftNavigation);
        assert_eq!(ReaderModePreferences::new("Long Strip", None).max_size(), 700);
        assert!(!ReaderModePreferences::new("Mine", None).default());

        let stored = ReaderModeValues { image_scale: Some(ImageScale::FitWidth), ..Default::default() };
        let custom = ReaderModePreferences::new("RTL", Some(&stored));
        assert_eq!(custom.image_scale(), ImageScale::FitWidth);
        assert_eq!(custom.direction(), Direction::Left);
    }
}
