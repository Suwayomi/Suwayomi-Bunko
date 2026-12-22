use super::direction::Direction;
use super::image_scale::ImageScale;
use super::navigation_mode::NavigationMode;

crate::core::text_enum! {
    pub enum DefaultReaderMode {
        Rtl = "RTL",
        Ltr = "LTR",
        Vertical = "Vertical",
        ContinuesVertical = "Continues Vertical",
        LongStrip = "Long Strip",
    }
}

impl DefaultReaderMode {
    pub fn continuous(self) -> bool {
        matches!(self, Self::ContinuesVertical | Self::LongStrip)
    }

    pub fn direction(self) -> Direction {
        match self {
            Self::Rtl => Direction::Left,
            Self::Ltr => Direction::Right,
            _ => Direction::Down,
        }
    }

    pub fn padding(self) -> i32 {
        0
    }

    pub fn image_scale(self) -> ImageScale {
        ImageScale::FitScreen
    }

    pub fn navigation_mode(self) -> NavigationMode {
        match self {
            Self::Rtl | Self::Ltr => NavigationMode::RightAndLeftNavigation,
            _ => NavigationMode::LNavigation,
        }
    }

    pub fn names() -> Vec<String> {
        Self::ALL.iter().map(|it| it.as_str().to_owned()).collect()
    }
}
