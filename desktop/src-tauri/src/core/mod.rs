pub mod axiom;
pub mod blocking;
pub mod budget;
pub mod cadence;
pub mod color;
pub mod cover_accent;
pub mod date_handler;
pub mod files;
pub mod flow;
pub mod gate;
pub mod image_kind;
pub mod line_file;
pub mod locale;
pub mod logfile;
pub mod mirror;
pub mod once;
pub mod prefs;
pub mod resample;
pub mod secrets;
pub mod theme;
pub mod time;
pub mod tones;
pub mod swatches;
pub mod url_component;

macro_rules! listed_enum {
    ($(#[$meta:meta])* $vis:vis enum $name:ident { $($(#[$vmeta:meta])* $variant:ident,)+ }) => {
        $(#[$meta])*
        $vis enum $name {
            $($(#[$vmeta])* $variant,)+
        }

        impl $name {
            pub const ALL: [Self; [$(stringify!($variant)),+].len()] = [$(Self::$variant),+];
        }
    };
}

macro_rules! text_enum {
    ($(#[$meta:meta])* $vis:vis enum $name:ident { $($(#[$vmeta:meta])* $variant:ident = $text:literal,)+ }) => {
        $crate::core::listed_enum! {
            $(#[$meta])*
            #[derive(Debug, Clone, Copy, PartialEq, Eq, serde::Serialize, serde::Deserialize, specta::Type)]
            $vis enum $name {
                $($(#[$vmeta])* #[serde(rename = $text)] $variant,)+
            }
        }

        impl $name {
            pub const fn as_str(self) -> &'static str {
                match self {
                    $(Self::$variant => $text,)+
                }
            }

            pub fn parse(text: &str) -> Option<Self> {
                match text {
                    $($text => Some(Self::$variant),)+
                    _ => None,
                }
            }
        }
    };
}

pub(crate) use listed_enum;
pub(crate) use text_enum;
