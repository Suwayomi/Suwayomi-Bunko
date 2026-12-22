use serde::Deserialize;

use super::auth_mode::AuthMode;
use super::database_type::DatabaseType;
use super::download_conversion::DownloadConversion;
use super::koreader_sync_checksum_method::KoreaderSyncChecksumMethod;
use super::koreader_sync_conflict_strategy::KoreaderSyncConflictStrategy;
use super::sort_order::SortOrder;
use super::web_ui_channel::WebUIChannel;
use super::web_ui_flavor::WebUIFlavor;
use super::web_ui_interface::WebUIInterface;

macro_rules! set_settings_input {
    ($($(#[$out:meta])* $field:ident: $ty:ty => $kind:ident,)+) => {
        #[derive(Clone, Default, Deserialize, specta::Type)]
        #[serde(default)]
        pub struct SetSettingsInput {
            $(#[specta(optional)] pub $field: Option<$ty>,)+
        }
    };
}

super::server_settings!(set_settings_input);
