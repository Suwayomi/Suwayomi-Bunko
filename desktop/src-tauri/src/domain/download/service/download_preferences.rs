use std::collections::HashSet;

use crate::core::mirror::Mirror;
use crate::state::AppSettings;

pub const DELETE_SLOTS: u32 = 5;

#[derive(PartialEq)]
struct Values {
    delete_after_reading: u32,
    delete_after_marked_read: bool,
    delete_bookmarked: bool,
    delete_excluded_categories: HashSet<i64>,
}

impl Values {
    fn of(settings: &AppSettings) -> Self {
        Self {
            delete_after_reading: settings.delete_after_reading,
            delete_after_marked_read: settings.delete_after_marked_read,
            delete_bookmarked: settings.delete_bookmarked,
            delete_excluded_categories: settings.delete_excluded_categories.iter().filter_map(|it| it.parse().ok()).collect(),
        }
    }
}

pub struct DownloadPreferences {
    values: Mirror<Values>,
}

impl DownloadPreferences {
    pub fn new(settings: &AppSettings) -> Self {
        Self { values: Mirror::new(settings, Values::of) }
    }

    pub fn update(&self, settings: &AppSettings) {
        self.values.update(settings);
    }

    pub fn delete_after_reading(&self) -> u32 {
        self.values.read(|v| v.delete_after_reading)
    }

    pub fn delete_after_marked_read(&self) -> bool {
        self.values.read(|v| v.delete_after_marked_read)
    }

    pub fn delete_bookmarked(&self) -> bool {
        self.values.read(|v| v.delete_bookmarked)
    }

    pub fn delete_excluded_categories(&self) -> HashSet<i64> {
        self.values.read(|v| v.delete_excluded_categories.clone())
    }
}
