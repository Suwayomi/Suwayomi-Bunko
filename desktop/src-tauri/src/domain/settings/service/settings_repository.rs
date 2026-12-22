use crate::core::flow::Flow;
use crate::domain::settings::model::about::About;
use crate::domain::settings::model::set_settings_input::SetSettingsInput;
use crate::domain::settings::model::settings::Settings;

pub trait SettingsRepository: Send + Sync {
    fn get_settings(&self) -> Flow<'_, Settings>;

    fn set_settings(&self, input: SetSettingsInput) -> Flow<'_, ()>;

    fn about_server(&self) -> Flow<'_, About>;

    fn clear_server_cache(&self, pages: bool, thumbnails: bool) -> Flow<'_, ()>;
}
