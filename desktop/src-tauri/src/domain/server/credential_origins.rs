use serde::Serialize;

use super::model::server_url_preference::{origin_label, parse_server_url};
use super::server_failover::{parse_fallback_origin, same_origin};

#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize, specta::Type)]
pub struct CredentialOrigins {
    pub primary: Option<String>,
    pub fallback: Option<String>,
}

pub fn credential_origins(server: &str, port: u16, path_prefix: &str, fallback: &str) -> CredentialOrigins {
    let Some(primary) = parse_server_url(server, port, path_prefix) else {
        return CredentialOrigins::default();
    };
    let backup = parse_fallback_origin(fallback, &primary).filter(|fb| !same_origin(fb, &primary));
    CredentialOrigins { primary: Some(origin_label(&primary)), fallback: backup.as_ref().map(origin_label) }
}

impl CredentialOrigins {
    pub fn moved_from(&self, old: &CredentialOrigins) -> bool {
        moved(old.primary.as_deref(), self.primary.as_deref()) || moved(old.fallback.as_deref(), self.fallback.as_deref())
    }
}

fn moved(old: Option<&str>, new: Option<&str>) -> bool {
    matches!((old, new), (Some(old), Some(new)) if old != new)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_a_move_between_real_origins_counts() {
        let at = |p: Option<&str>, f: Option<&str>| CredentialOrigins { primary: p.map(Into::into), fallback: f.map(Into::into) };
        let home = at(Some("http://nas:4567"), Some("http://100.64.0.2:4567"));
        assert!(!home.moved_from(&home));
        assert!(at(Some("http://other:4567"), home.fallback.as_deref()).moved_from(&home));
        assert!(!at(None, home.fallback.as_deref()).moved_from(&home));
        assert!(!at(home.primary.as_deref(), Some("http://x:1")).moved_from(&at(home.primary.as_deref(), None)));
    }

    #[test]
    fn origins_come_from_the_typed_address() {
        let origins = credential_origins("nas", 4567, "", "100.64.0.2");
        assert_eq!(origins.primary.as_deref(), Some("http://nas:4567"));
        assert_eq!(origins.fallback.as_deref(), Some("http://100.64.0.2:4567"));
        assert_eq!(credential_origins("nas", 4567, "", "nas:4567").fallback, None);
    }
}
