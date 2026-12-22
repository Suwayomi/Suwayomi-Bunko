use crate::state::AppSettings;

pub const DEFAULT_MODE: &str = "RTL";

pub struct ReaderPreferences<'a> {
    settings: &'a AppSettings,
}

impl<'a> ReaderPreferences<'a> {
    pub fn new(settings: &'a AppSettings) -> Self {
        Self { settings }
    }

    pub fn image_save_folder(&self) -> &'a str {
        &self.settings.reader_image_save_folder
    }
}
