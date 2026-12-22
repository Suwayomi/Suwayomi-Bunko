use crate::core::flow::forward_interactor;
use crate::domain::settings::model::set_settings_input::SetSettingsInput;
use crate::domain::settings::service::settings_repository::SettingsRepository;

forward_interactor! {
    SetSettings(settings_repository: SettingsRepository)
    fn(input: SetSettingsInput) -> () = set_settings(input),
    "Failed to set server settings"
}
