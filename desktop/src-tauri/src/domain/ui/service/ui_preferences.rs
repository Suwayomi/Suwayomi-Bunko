use crate::core::mirror::Mirror;
use crate::state::AppSettings;

pub struct UiPreferences {
    incognito: Mirror<bool>,
}

impl UiPreferences {
    pub fn new(settings: &AppSettings) -> Self {
        Self { incognito: Mirror::new(settings, |s| s.incognito) }
    }

    pub fn update(&self, settings: &AppSettings) {
        self.incognito.update(settings);
    }

    pub fn incognito(&self) -> bool {
        self.incognito.get()
    }
}
