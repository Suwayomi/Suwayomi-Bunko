use crate::core::flow::forward_interactor;
use crate::domain::settings::model::settings::Settings;
use crate::domain::settings::service::settings_repository::SettingsRepository;

forward_interactor! {
    GetSettings(settings_repository: SettingsRepository)
    fn() -> Settings = get_settings(),
    "Failed to get server settings"
}
