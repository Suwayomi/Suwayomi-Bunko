use crate::core::mirror::Mirror;
use crate::state::AppSettings;

pub struct UpdatePreferences {
    enabled: Mirror<bool>,
}

impl UpdatePreferences {
    pub fn new(settings: &AppSettings) -> Self {
        Self { enabled: Mirror::new(settings, |s| s.update_checker_enabled) }
    }

    pub fn update(&self, settings: &AppSettings) {
        self.enabled.update(settings);
    }

    pub fn enabled(&self) -> bool {
        self.enabled.get()
    }
}
