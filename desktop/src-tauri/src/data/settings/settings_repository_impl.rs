use std::sync::Arc;

use crate::core::flow::Flow;

use crate::data::graphql::{about_server, all_settings, clear_server_cache, set_settings, AboutServer, AllSettings, ClearServerCache, SetSettings};
use crate::data::scalars::long_string_scalar::int;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::settings::model::about::About;
use crate::domain::settings::model::auth_mode::AuthMode;
use crate::domain::settings::model::database_type::DatabaseType;
use crate::domain::settings::model::koreader_sync_checksum_method::KoreaderSyncChecksumMethod;
use crate::domain::settings::model::koreader_sync_conflict_strategy::KoreaderSyncConflictStrategy;
use crate::domain::settings::model::sort_order::SortOrder;
use crate::domain::settings::model::web_ui_channel::WebUIChannel;
use crate::domain::settings::model::web_ui_flavor::WebUIFlavor;
use crate::domain::settings::model::web_ui_interface::WebUIInterface;
use crate::domain::settings::model::download_conversion::DownloadConversion;
use crate::domain::settings::model::server_settings;
use crate::domain::settings::model::set_settings_input::SetSettingsInput;
use crate::domain::settings::model::settings::Settings;
use crate::domain::settings::service::settings_repository::SettingsRepository;

pub struct SettingsRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl SettingsRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl SettingsRepository for SettingsRepositoryImpl {
    fn get_settings(&self) -> Flow<'_, Settings> {
        Box::pin(async move {
            let data = self.apollo_client.query::<AllSettings>(all_settings::Variables).await?;
            Ok(to_settings(data.settings))
        })
    }

    fn set_settings(&self, input: SetSettingsInput) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<SetSettings>(to_variables(input)).await?;
            Ok(())
        })
    }

    fn about_server(&self) -> Flow<'_, About> {
        Box::pin(async move {
            let data = self.apollo_client.query::<AboutServer>(about_server::Variables).await?;
            let about = data.about_server;
            Ok(About { name: about.name, version: about.version, build_type: about.build_type, build_time: about.build_time.0 })
        })
    }

    fn clear_server_cache(&self, pages: bool, thumbnails: bool) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = clear_server_cache::Variables { pages, thumbnails };
            self.apollo_client.mutation::<ClearServerCache>(variables).await?;
            Ok(())
        })
    }
}

trait FromWire<G> {
    fn from_wire(value: G) -> Self;
}

trait ToWire<G> {
    fn to_wire(self) -> Option<G>;
}

macro_rules! wire_enums {
    ($($domain:ident { $($variant:ident = $wire:ident),+ $(,)? })+) => {$(
        impl FromWire<all_settings::$domain> for $domain {
            fn from_wire(value: all_settings::$domain) -> Self {
                match value {
                    $(all_settings::$domain::$wire => Self::$variant,)+
                    all_settings::$domain::Other(name) => {
                        tracing::warn!("The server sent {} {name:?}, which this app does not know", stringify!($domain));
                        Self::Unknown
                    }
                }
            }
        }

        impl ToWire<set_settings::$domain> for $domain {
            fn to_wire(self) -> Option<set_settings::$domain> {
                match self {
                    $(Self::$variant => Some(set_settings::$domain::$wire),)+
                    Self::Unknown => None,
                }
            }
        }
    )+};
}

wire_enums! {
    AuthMode { None = NONE, BasicAuth = BASIC_AUTH, SimpleLogin = SIMPLE_LOGIN, UiLogin = UI_LOGIN }
    DatabaseType { H2 = H2, Postgresql = POSTGRESQL }
    KoreaderSyncChecksumMethod { Binary = BINARY, Filename = FILENAME }
    KoreaderSyncConflictStrategy { Prompt = PROMPT, KeepLocal = KEEP_LOCAL, KeepRemote = KEEP_REMOTE, Disabled = DISABLED }
    SortOrder {
        Asc = ASC,
        Desc = DESC,
        AscNullsFirst = ASC_NULLS_FIRST,
        DescNullsFirst = DESC_NULLS_FIRST,
        AscNullsLast = ASC_NULLS_LAST,
        DescNullsLast = DESC_NULLS_LAST,
    }
    WebUIChannel { Bundled = BUNDLED, Stable = STABLE, Preview = PREVIEW }
    WebUIFlavor { Webui = WEBUI, Vui = VUI, Custom = CUSTOM }
    WebUIInterface { Browser = BROWSER, Electron = ELECTRON }
}

macro_rules! from_wire {
    (same, $e:expr) => {
        $e
    };
    (int, $e:expr) => {
        int($e)
    };
    (named, $e:expr) => {
        FromWire::from_wire($e)
    };
    (conversions, $e:expr) => {
        $e.into_iter().map(|c| DownloadConversion { compression_level: c.compression_level, mime_type: c.mime_type, target: c.target }).collect()
    };
}

macro_rules! to_wire {
    (same, $e:expr) => {
        $e
    };
    (int, $e:expr) => {
        $e.map(i64::from)
    };
    (named, $e:expr) => {
        $e.and_then(ToWire::to_wire)
    };
    (conversions, $e:expr) => {
        $e.map(|list| {
            list.into_iter()
                .map(|c| set_settings::SettingsDownloadConversionTypeInput { compression_level: c.compression_level, mime_type: c.mime_type, target: c.target })
                .collect()
        })
    };
}

macro_rules! mapping {
    ($($(#[$out:meta])* $field:ident: $ty:ty => $kind:ident,)+) => {
        fn to_settings(s: all_settings::SettingsTypeFragment) -> Settings {
            Settings { $($field: from_wire!($kind, s.$field),)+ }
        }

        fn to_variables(input: SetSettingsInput) -> set_settings::Variables {
            set_settings::Variables { $($field: to_wire!($kind, input.$field),)+ }
        }
    };
}

server_settings!(mapping);

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn enums_cross_the_wire_by_name_and_unknown_is_never_sent() {
        assert_eq!(AuthMode::from_wire(all_settings::AuthMode::UI_LOGIN), AuthMode::UiLogin);
        assert_eq!(SortOrder::from_wire(all_settings::SortOrder::DESC_NULLS_LAST), SortOrder::DescNullsLast);
        assert_eq!(WebUIFlavor::from_wire(all_settings::WebUIFlavor::Other("NEXT".to_owned())), WebUIFlavor::Unknown);
        assert!(matches!(KoreaderSyncConflictStrategy::KeepRemote.to_wire(), Some(set_settings::KoreaderSyncConflictStrategy::KEEP_REMOTE)));
        assert!(AuthMode::Unknown.to_wire().is_none());
        let variables = to_variables(SetSettingsInput { auth_mode: Some(AuthMode::Unknown), ..Default::default() });
        assert!(variables.auth_mode.is_none());
    }
}
