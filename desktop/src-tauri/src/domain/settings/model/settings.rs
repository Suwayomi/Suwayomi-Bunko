use serde::Serialize;

use super::auth_mode::AuthMode;
use super::database_type::DatabaseType;
use super::download_conversion::DownloadConversion;
use super::koreader_sync_checksum_method::KoreaderSyncChecksumMethod;
use super::koreader_sync_conflict_strategy::KoreaderSyncConflictStrategy;
use super::sort_order::SortOrder;
use super::web_ui_channel::WebUIChannel;
use super::web_ui_flavor::WebUIFlavor;
use super::web_ui_interface::WebUIInterface;

macro_rules! settings {
    ($($(#[$out:meta])* $field:ident: $ty:ty => $kind:ident,)+) => {
        #[derive(Clone, Serialize, specta::Type)]
        pub struct Settings {
            $($(#[$out])* pub $field: $ty,)+
        }
    };
}

super::server_settings!(settings);
