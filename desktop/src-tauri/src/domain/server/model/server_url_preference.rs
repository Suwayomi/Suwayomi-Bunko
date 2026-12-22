use url::Url;

use crate::domain::server::server_failover::{has_explicit_port, same_origin};

pub fn server_resource(base: &Url, path: &str) -> Option<Url> {
    let joined = format!("{}/{}", base.as_str().trim_end_matches('/'), path.trim_start_matches('/'));
    let url = Url::parse(&joined).ok()?;
    same_origin(&url, base).then_some(url)
}

pub fn parse_server_url(server: &str, port: u16, path_prefix: &str) -> Option<Url> {
    let trimmed = server.trim();
    if trimmed.is_empty() {
        return None;
    }
    let with_scheme = if trimmed.contains("://") { trimmed.to_owned() } else { format!("http://{trimmed}") };
    let with_scheme = with_scheme.trim_end_matches('/');
    if with_scheme.split_once("://").is_none_or(|(_, rest)| rest.is_empty()) {
        return None;
    }
    let mut url = Url::parse(with_scheme).ok()?;
    if !matches!(url.scheme(), "http" | "https") || url.host_str().is_none_or(str::is_empty) {
        return None;
    }
    if !url.username().is_empty() || url.password().is_some() {
        return None;
    }
    if !has_explicit_port(with_scheme) && port != 0 {
        url.set_port(Some(port)).ok()?;
    }
    let prefix = path_prefix.trim().trim_matches('/');
    if !prefix.is_empty() {
        url.set_path(&format!("/{prefix}"));
    }
    url.set_query(None);
    url.set_fragment(None);
    Some(url)
}

pub fn origin_label(url: &Url) -> String {
    match url.port_or_known_default() {
        Some(port) => format!("{}://{}:{port}", url.scheme(), url.host_str().unwrap_or_default()),
        None => format!("{}://{}", url.scheme(), url.host_str().unwrap_or_default()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn server_urls_get_a_scheme_port_and_prefix() {
        let url = parse_server_url("nas.lan", 4567, "").unwrap();
        assert_eq!(url.as_str(), "http://nas.lan:4567/");
        let url = parse_server_url("https://manga.example.org:8443/", 4567, "/suwayomi/").unwrap();
        assert_eq!(url.as_str(), "https://manga.example.org:8443/suwayomi");
        assert_eq!(parse_server_url("https://manga.example.org", 0, "").unwrap().as_str(), "https://manga.example.org/");
        assert!(parse_server_url("", 4567, "").is_none());
        assert!(parse_server_url("ftp://nas", 4567, "").is_none());
        assert!(parse_server_url("http://", 4567, "").is_none());
        assert!(parse_server_url("http://user:pw@nas", 4567, "").is_none());
    }

    #[test]
    fn resources_never_leave_the_server() {
        let base = parse_server_url("http://nas:4567", 0, "prefix").unwrap();
        assert_eq!(server_resource(&base, "/api/graphql").unwrap().as_str(), "http://nas:4567/prefix/api/graphql");
        assert!(server_resource(&base, "@evil.host/x").is_some_and(|u| u.host_str() == Some("nas")));
        let plain = parse_server_url("http://nas:4567", 0, "").unwrap();
        assert!(server_resource(&plain, "//evil.host/x").is_none_or(|u| u.host_str() == Some("nas")));
    }

}
