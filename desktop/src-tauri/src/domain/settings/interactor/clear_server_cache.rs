use crate::core::flow::forward_interactor;
use crate::domain::settings::service::settings_repository::SettingsRepository;

forward_interactor! {
    ClearServerCache(settings_repository: SettingsRepository)
    fn(pages: bool, thumbnails: bool) -> () = clear_server_cache(pages, thumbnails),
    "Failed to clear server cache"
}
