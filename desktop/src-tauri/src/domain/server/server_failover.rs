use std::sync::{Mutex, PoisonError};
use std::time::{Duration, Instant};

use url::Url;

use super::connection_error::ConnectionError;
use crate::error::{AppError, AppResult};

pub const PRIMARY_CONNECT_TIMEOUT: Duration = Duration::from_secs(3);
const PRIMARY_RECHECK: Duration = Duration::from_secs(120);

pub fn has_explicit_port(address: &str) -> bool {
    let after_scheme = address.split_once("://").map_or(address, |(_, rest)| rest);
    let authority = after_scheme.split('/').next().unwrap_or("");
    let host_port = authority.rsplit_once('@').map_or(authority, |(_, hp)| hp);
    if let Some(rest) = host_port.strip_prefix('[') {
        rest.split_once(']').is_some_and(|(_, tail)| tail.starts_with(':'))
    } else {
        host_port.contains(':')
    }
}

pub fn origin(url: &Url) -> Option<Url> {
    let mut origin = Url::parse(&format!("{}://{}", url.scheme(), url.host_str()?)).ok()?;
    origin.set_port(url.port()).ok()?;
    Some(origin)
}

pub fn same_origin(a: &Url, b: &Url) -> bool {
    a.scheme() == b.scheme() && a.host_str() == b.host_str() && a.port_or_known_default() == b.port_or_known_default()
}

fn with_origin(url: &Url, origin: &Url) -> Option<Url> {
    let mut moved = url.clone();
    moved.set_scheme(origin.scheme()).ok()?;
    moved.set_host(origin.host_str()).ok()?;
    moved.set_port(origin.port()).ok()?;
    Some(moved)
}

pub fn parse_fallback_origin(text: &str, primary: &Url) -> Option<Url> {
    let trimmed = text.trim().trim_end_matches('/');
    if trimmed.is_empty() {
        return None;
    }
    let typed_scheme = trimmed.contains("://");
    let full = if typed_scheme { trimmed.to_owned() } else { format!("{}://{trimmed}", primary.scheme()) };
    let url = Url::parse(&full).ok()?;
    if !matches!(url.scheme(), "http" | "https") || url.host_str().is_none_or(str::is_empty) {
        return None;
    }
    let mut origin = origin(&url)?;
    let inherit_port = !has_explicit_port(trimmed) && (!typed_scheme || url.scheme() == primary.scheme());
    if inherit_port {
        origin.set_port(primary.port()).ok()?;
    }
    Some(origin)
}

pub struct ServerFailover {
    primary: Url,
    fallback: Url,
    on_fallback_since: Mutex<Option<Instant>>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Side {
    Primary,
    Fallback,
}

impl ServerFailover {
    pub fn new(primary: Url, fallback: Url) -> Self {
        Self { primary, fallback, on_fallback_since: Mutex::new(None) }
    }

    pub async fn intercept<F, Fut>(&self, url: &Url, proceed: F) -> AppResult<reqwest::Response>
    where
        F: Fn(Url, bool) -> Fut,
        Fut: std::future::Future<Output = Result<reqwest::Response, reqwest::Error>>,
    {
        if !same_origin(url, &self.primary) {
            return proceed(url.clone(), false).await.map_err(AppError::from);
        }
        let since = *self.on_fallback_since.lock().unwrap_or_else(PoisonError::into_inner);
        let (first, second) = if since.is_none_or(|since| since.elapsed() > PRIMARY_RECHECK) {
            (Side::Primary, Side::Fallback)
        } else {
            (Side::Fallback, Side::Primary)
        };
        match proceed(self.address(url, first)?, first == Side::Primary).await {
            Ok(response) => {
                if first == Side::Primary {
                    self.set_since(None);
                }
                Ok(response)
            }
            Err(e) if is_unreachable(&e) => {
                if first == Side::Primary {
                    tracing::info!("Primary server unreachable ({e}), switching to fallback");
                }
                match proceed(self.address(url, second)?, second == Side::Primary).await {
                    Ok(response) => {
                        self.set_since((second == Side::Fallback).then(Instant::now));
                        Ok(response)
                    }
                    Err(f) if first == Side::Primary => Err(failover_exception(e.into(), f.into())),
                    Err(p) => Err(failover_exception(p.into(), e.into())),
                }
            }
            Err(e) => Err(e.into()),
        }
    }

    fn address(&self, url: &Url, side: Side) -> AppResult<Url> {
        match side {
            Side::Primary => with_origin(url, &self.primary).ok_or_else(|| AppError::Validation("Server address is invalid".to_owned())),
            Side::Fallback => with_origin(url, &self.fallback).ok_or_else(|| AppError::Validation("Fallback address is invalid".to_owned())),
        }
    }

    fn set_since(&self, value: Option<Instant>) {
        *self.on_fallback_since.lock().unwrap_or_else(PoisonError::into_inner) = value;
    }
}

fn failover_exception(primary: AppError, fallback: AppError) -> AppError {
    AppError::Connection {
        kind: fallback.connection_error().unwrap_or(ConnectionError::Unreachable),
        detail: format!("{primary}\n{fallback}"),
        connect_timeout: fallback.is_connect_timeout(),
    }
}

fn is_unreachable(err: &reqwest::Error) -> bool {
    err.is_connect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::server::model::server_url_preference::parse_server_url;

    #[test]
    fn fallback_inherits_the_primary_port_unless_given_one() {
        let primary = parse_server_url("http://192.168.1.5", 4567, "").unwrap();
        assert_eq!(parse_fallback_origin("100.64.0.2", &primary).unwrap().as_str(), "http://100.64.0.2:4567/");
        assert_eq!(parse_fallback_origin("100.64.0.2:9000", &primary).unwrap().as_str(), "http://100.64.0.2:9000/");
        assert_eq!(parse_fallback_origin("https://vpn.example", &primary).unwrap().as_str(), "https://vpn.example/");
        assert!(parse_fallback_origin("  ", &primary).is_none());
        assert!(has_explicit_port("http://[::1]:80/x"));
        assert!(!has_explicit_port("http://[::1]/x"));
    }

    #[tokio::test]
    async fn tries_the_other_side_when_one_is_unreachable_and_remembers_the_fallback() {
        use std::collections::HashSet;

        let primary = Url::parse("http://primary.test:4567/").unwrap();
        let failover = ServerFailover::new(primary, Url::parse("http://fallback.test:4567/").unwrap());
        let down: Mutex<HashSet<&str>> = Mutex::new(HashSet::new());
        let tried: Mutex<Vec<String>> = Mutex::new(Vec::new());
        let proceed = |url: Url, is_primary: bool| {
            let host = url.host_str().unwrap_or_default().to_owned();
            assert_eq!(is_primary, host == "primary.test");
            let unreachable = down.lock().unwrap().contains(host.as_str());
            let refused = format!("http://127.0.0.1:1/{host}");
            tried.lock().unwrap().push(host);
            async move {
                if unreachable {
                    Err(reqwest::Client::new().get(refused).send().await.unwrap_err())
                } else {
                    Ok(reqwest::Response::from(tauri::http::Response::new(Vec::<u8>::new())))
                }
            }
        };
        let url = Url::parse("http://primary.test:4567/api/graphql").unwrap();
        let send = async |down_now: &[&'static str]| {
            *down.lock().unwrap() = down_now.iter().copied().collect();
            tried.lock().unwrap().clear();
            let result = failover.intercept(&url, &proceed).await;
            (result, tried.lock().unwrap().join(" "))
        };

        let (result, tried) = send(&[]).await;
        assert!(result.is_ok());
        assert_eq!(tried, "primary.test");
        let (result, tried) = send(&["primary.test"]).await;
        assert!(result.is_ok());
        assert_eq!(tried, "primary.test fallback.test");
        let (result, tried) = send(&[]).await;
        assert!(result.is_ok());
        assert_eq!(tried, "fallback.test");
        let (result, tried) = send(&["fallback.test"]).await;
        assert!(result.is_ok());
        assert_eq!(tried, "fallback.test primary.test");
        for order in ["primary.test fallback.test", "fallback.test primary.test"] {
            let (result, tried) = send(&["primary.test", "fallback.test"]).await;
            assert_eq!(tried, order);
            let detail = result.unwrap_err().to_string();
            let (primary, fallback) = detail.split_once('\n').unwrap();
            assert!(primary.contains("primary.test") && fallback.contains("fallback.test"), "{detail}");
            assert!(send(&["primary.test"]).await.0.is_ok());
        }
        let elsewhere = Url::parse("http://other.test/x").unwrap();
        assert!(failover.intercept(&elsewhere, &proceed).await.is_ok());
    }

    #[test]
    fn when_both_sides_fail_the_fallback_names_the_kind() {
        let refused = || AppError::connection(ConnectionError::Unreachable, "refused");
        let silent = || AppError::connection(ConnectionError::Timeout, "silent");
        let unconnected = || AppError::Connection { kind: ConnectionError::Unreachable, detail: "no answer".to_owned(), connect_timeout: true };
        let cases = [
            (refused(), silent(), ConnectionError::Timeout, false),
            (silent(), refused(), ConnectionError::Unreachable, false),
            (refused(), unconnected(), ConnectionError::Unreachable, true),
            (unconnected(), refused(), ConnectionError::Unreachable, false),
        ];
        for (primary, fallback, kind, connect_timeout) in cases {
            let err = failover_exception(primary, fallback);
            assert_eq!((err.connection_error(), err.is_connect_timeout()), (Some(kind), connect_timeout), "{err}");
        }
    }
}
