use std::sync::{Arc, PoisonError, RwLock};
use std::time::Duration;

use base64::Engine;
use bytes::Bytes;
use reqwest::header::{HeaderName, HeaderValue, AUTHORIZATION, CONTENT_LENGTH, CONTENT_TYPE, COOKIE, SET_COOKIE, WWW_AUTHENTICATE};
use reqwest::{Method, StatusCode};
use tokio_tungstenite::tungstenite::http::Response;
use url::Url;

use super::connection_error::ConnectionError;
use super::host_lookup::SystemResolver;
use super::model::auth::Auth;
use super::model::proxy::Proxy;
use super::model::server_url_preference::server_resource;
use super::public_address;
use super::server_failover::{parse_fallback_origin, same_origin, ServerFailover, PRIMARY_CONNECT_TIMEOUT};
use super::service::server_preferences::ServerPreferences;
use super::stall_guard::StallGuard;
use crate::core::cadence::HTTP_RETRY;
use crate::domain::user::interactor::user_refresh_ui::LazyUserRefreshUI;
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::error::{AppError, AppResult};

pub const PROBE_QUERY: &str = r#"{"query":"{ aboutServer { name } }"}"#;
const SESSION_COOKIE: &str = "JSESSIONID=";
const CSRF_COOKIE: &str = "suwayomi-basic-csrf=";
const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const REQUEST_TIMEOUT: Duration = Duration::from_secs(60);
const SOCKET_TIMEOUT: Duration = Duration::from_secs(45);
const ANSWER_TIMEOUT: Duration = Duration::from_secs(300);
const NO_TOTAL: Duration = Duration::MAX;

#[derive(Debug, Clone, PartialEq)]
struct HttpConfig {
    pub server_url: Url,
    pub fallback_server: String,
    pub proxy: Proxy,
    pub proxy_host: String,
    pub proxy_port: u16,
    pub auth: Auth,
}

impl HttpConfig {
    pub fn of(preferences: &ServerPreferences, with_auth: bool) -> Option<Self> {
        preferences.read(|v| {
            Some(Self {
                server_url: v.server_url()?,
                fallback_server: v.fallback_server.clone(),
                proxy: v.proxy,
                proxy_host: v.proxy_host.clone(),
                proxy_port: v.proxy_port,
                auth: if with_auth { v.auth } else { Auth::None },
            })
        })
    }
}

#[derive(Debug, Clone)]
pub enum Body {
    Empty,
    Json(Bytes),
    Form(Vec<(String, String)>),
    Parts { content_type: String, parts: Arc<[Bytes]> },
}

#[derive(Debug, Clone)]
pub struct Call {
    pub method: Method,
    pub path: String,
    pub body: Body,
    is_download: bool,
}

impl Call {
    fn new(method: Method, path: impl Into<String>, body: Body) -> Self {
        Self { method, path: path.into(), body, is_download: false }
    }

    pub fn get(path: impl Into<String>) -> Self {
        Self::new(Method::GET, path, Body::Empty)
    }

    pub fn download(path: impl Into<String>) -> Self {
        Self { is_download: true, ..Self::get(path) }
    }

    pub fn post_json(path: impl Into<String>, json: Bytes) -> Self {
        Self::new(Method::POST, path, Body::Json(json))
    }

    pub fn post_form(path: impl Into<String>, fields: Vec<(String, String)>) -> Self {
        Self::new(Method::POST, path, Body::Form(fields))
    }

    pub fn post_parts(path: impl Into<String>, content_type: String, parts: Vec<Bytes>) -> Self {
        Self::new(Method::POST, path, Body::Parts { content_type, parts: parts.into() })
    }

    fn is_idempotent(&self) -> bool {
        matches!(self.method, Method::GET | Method::HEAD | Method::OPTIONS)
    }

    fn is_multipart(&self) -> bool {
        matches!(&self.body, Body::Parts { content_type, .. } if content_type.starts_with("multipart/"))
    }
}

pub type Header = (HeaderName, HeaderValue);

struct Clients {
    primary: reqwest::Client,
    other: reqwest::Client,
}

impl Clients {
    fn new(config: &HttpConfig, has_fallback: bool, is_limited: bool) -> AppResult<Self> {
        let other = build(config, CONNECT_TIMEOUT, is_limited)?;
        let primary = if has_fallback { build(config, PRIMARY_CONNECT_TIMEOUT, is_limited)? } else { other.clone() };
        Ok(Self { primary, other })
    }

    fn of(&self, primary: bool) -> &reqwest::Client {
        if primary {
            &self.primary
        } else {
            &self.other
        }
    }
}

struct HttpClient {
    config: HttpConfig,
    clients: Clients,
    unlimited_clients: Clients,
    failover: Option<ServerFailover>,
}

impl HttpClient {
    fn new(config: HttpConfig) -> AppResult<Self> {
        let fallback = parse_fallback_origin(&config.fallback_server, &config.server_url)
            .filter(|fallback| !same_origin(fallback, &config.server_url));
        let failover = fallback.and_then(|fallback| {
            let primary = super::server_failover::origin(&config.server_url)?;
            Some(ServerFailover::new(primary, fallback))
        });
        let clients = Clients::new(&config, failover.is_some(), true)?;
        let unlimited_clients = Clients::new(&config, failover.is_some(), false)?;
        Ok(Self { config, clients, unlimited_clients, failover })
    }

    async fn proceed(&self, call: &Call, url: &Url, headers: &[Header]) -> AppResult<reqwest::Response> {
        let guard = StallGuard::new(ANSWER_TIMEOUT);
        let is_guarded = matches!(call.body, Body::Parts { .. });
        let clients = if is_guarded { &self.unlimited_clients } else { &self.clients };
        let send = |url: Url, primary: bool| {
            let mut request = clients.of(primary).request(call.method.clone(), url);
            for (name, value) in headers {
                request = request.header(name, value.clone());
            }
            request = match &call.body {
                Body::Empty => request,
                Body::Json(bytes) => request.header(CONTENT_TYPE, "application/json").body(bytes.clone()),
                Body::Form(fields) => request.form(fields),
                Body::Parts { content_type, parts } => request
                    .header(CONTENT_TYPE, content_type.as_str())
                    .header(CONTENT_LENGTH, parts.iter().map(Bytes::len).sum::<usize>())
                    .body(guard.body(parts)),
            };
            if call.is_download {
                request = request.timeout(NO_TOTAL);
            }
            request.send()
        };
        let sent = async {
            match &self.failover {
                Some(failover) => failover.intercept(url, send).await,
                None => send(url.clone(), false).await.map_err(AppError::from),
            }
        };
        let response = if is_guarded { guard.answer(guard.watch(sent).await?) } else { sent.await? };
        Ok(reveal_unauthorized(response))
    }
}

fn builder(connect: Duration) -> reqwest::ClientBuilder {
    reqwest::Client::builder()
        .dns_resolver(Arc::new(SystemResolver))
        .user_agent(concat!("Bunko-Desktop/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(connect)
}

fn limited(builder: reqwest::ClientBuilder) -> reqwest::ClientBuilder {
    builder.read_timeout(SOCKET_TIMEOUT).timeout(REQUEST_TIMEOUT)
}

fn build(config: &HttpConfig, connect: Duration, is_limited: bool) -> AppResult<reqwest::Client> {
    let builder = builder(connect)
        .pool_idle_timeout(Duration::from_secs(30))
        .pool_max_idle_per_host(5)
        .redirect(reqwest::redirect::Policy::none());
    #[cfg(target_os = "linux")]
    let builder = if is_limited { builder } else { builder.tcp_user_timeout(None) };
    let builder = if is_limited { limited(builder) } else { builder };
    let builder = match proxy(config) {
        Some(proxy) => builder.proxy(proxy),
        None => builder.no_proxy(),
    };
    Ok(builder.build()?)
}

fn proxy(config: &HttpConfig) -> Option<reqwest::Proxy> {
    proxy_of(config.proxy, &config.proxy_host, config.proxy_port)
}

fn proxy_of(kind: Proxy, host: &str, port: u16) -> Option<reqwest::Proxy> {
    let scheme = match kind {
        Proxy::NoProxy => return None,
        Proxy::HttpProxy => "http",
        Proxy::SocksProxy => "socks5h",
    };
    let host = host.trim();
    if host.is_empty() || port == 0 {
        return None;
    }
    reqwest::Proxy::all(format!("{scheme}://{host}:{port}")).ok()
}

type ProxyConfig = (Proxy, String, u16);

pub struct ExternalHttp {
    server_preferences: Arc<ServerPreferences>,
    current: RwLock<Option<(ProxyConfig, reqwest::Client)>>,
}

impl ExternalHttp {
    pub fn new(server_preferences: Arc<ServerPreferences>) -> Self {
        Self { server_preferences, current: RwLock::new(None) }
    }

    pub fn client(&self) -> AppResult<reqwest::Client> {
        let config: ProxyConfig = self.server_preferences.read(|v| (v.proxy, v.proxy_host.clone(), v.proxy_port));
        if let Some((built_for, client)) = self.current.read().unwrap_or_else(PoisonError::into_inner).as_ref() {
            if *built_for == config {
                return Ok(client.clone());
            }
        }
        let client = external_client_with(proxy_of(config.0, &config.1, config.2))?;
        *self.current.write().unwrap_or_else(PoisonError::into_inner) = Some((config, client.clone()));
        Ok(client)
    }
}

fn external_client_with(proxy: Option<reqwest::Proxy>) -> AppResult<reqwest::Client> {
    let builder = limited(builder(CONNECT_TIMEOUT)).redirect(public_address::redirect_policy());
    let builder = match proxy {
        Some(proxy) => builder.proxy(proxy),
        None => builder.no_proxy().dns_resolver(Arc::new(public_address::PublicResolver)),
    };
    Ok(builder.build()?)
}

pub struct Http {
    with_auth: bool,
    server_preferences: Arc<ServerPreferences>,
    user_preferences: Arc<UserPreferences>,
    user_refresh_ui: LazyUserRefreshUI,
    state: RwLock<Option<Arc<HttpClient>>>,
}

impl Http {
    pub fn new(
        with_auth: bool,
        server_preferences: Arc<ServerPreferences>,
        user_preferences: Arc<UserPreferences>,
        user_refresh_ui: LazyUserRefreshUI,
    ) -> AppResult<Self> {
        let http = Self { with_auth, server_preferences, user_preferences, user_refresh_ui, state: RwLock::new(None) };
        http.refresh()?;
        Ok(http)
    }


    pub fn refresh(&self) -> AppResult<()> {
        let next = HttpConfig::of(&self.server_preferences, self.with_auth);
        let current = self.current();
        if current.as_ref().map(|c| &c.config) == next.as_ref() {
            return Ok(());
        }
        let client = next.map(HttpClient::new).transpose()?.map(Arc::new);
        *self.state.write().unwrap_or_else(PoisonError::into_inner) = client;
        Ok(())
    }

    fn current(&self) -> Option<Arc<HttpClient>> {
        self.state.read().unwrap_or_else(PoisonError::into_inner).clone()
    }

    pub fn server_url(&self) -> Option<Url> {
        self.current().map(|c| c.config.server_url.clone())
    }

    pub async fn send(&self, call: &Call) -> AppResult<reqwest::Response> {
        self.send_with(call, None).await
    }

    pub async fn execute(&self, call: &Call, headers: &[Header]) -> AppResult<reqwest::Response> {
        let (client, url) = self.target(call)?;
        if let Some(cookie) = upload_cookie(&client, call, &url, headers).await? {
            return retrying(&client, call, &url, &[headers, &[cookie]].concat()).await;
        }
        retrying(&client, call, &url, headers).await
    }

    pub async fn execute_once(&self, call: &Call, headers: &[Header]) -> AppResult<reqwest::Response> {
        let (client, url) = self.target(call)?;
        client.proceed(call, &url, headers).await
    }

    fn target(&self, call: &Call) -> AppResult<(Arc<HttpClient>, Url)> {
        let client = self.current().ok_or_else(|| AppError::Validation("No server address is set".to_owned()))?;
        let url = server_resource(&client.config.server_url, &call.path)
            .ok_or_else(|| AppError::Validation(format!("'{}' is not a server path", call.path)))?;
        Ok((client, url))
    }

    pub async fn send_with(&self, call: &Call, header: Option<Header>) -> AppResult<reqwest::Response> {
        let (client, url) = self.target(call)?;
        let auth = client.config.auth;
        let stale = self.user_preferences.credential(auth);
        let header = header.or_else(|| self.plugin_header(&client.config));
        let response = retrying(&client, call, &url, header.as_slice()).await?;
        if !matches!(auth, Auth::Simple | Auth::Ui) || !is_auth_failure(response.status()) {
            return expect_success(response);
        }
        let renewed = match self.user_refresh_ui.get() {
            Some(refresh) => refresh.recover(auth, &stale).await,
            None => None,
        };
        match renewed.filter(|fresh| *fresh != stale) {
            Some(_) => expect_success(retrying(&client, call, &url, self.plugin_header(&client.config).as_slice()).await?),
            None => expect_success(response),
        }
    }

    fn plugin_header(&self, config: &HttpConfig) -> Option<Header> {
        auth_header(config.auth, &self.server_preferences, &self.user_preferences)
    }
}

pub fn auth_header(auth: Auth, server_preferences: &ServerPreferences, user_preferences: &UserPreferences) -> Option<Header> {
    match auth {
        Auth::None => None,
        Auth::Basic => basic_header(&server_preferences.auth_username(), &server_preferences.auth_password().get()),
        Auth::Simple => session_header(&user_preferences.simple_session().get()),
        Auth::Ui => secret_header(AUTHORIZATION, "Bearer ", &user_preferences.ui_access_token().get()),
    }
}

fn basic_header(username: &str, password: &str) -> Option<Header> {
    if username.is_empty() && password.is_empty() {
        return None;
    }
    let encoded = base64::engine::general_purpose::STANDARD.encode(format!("{username}:{password}"));
    sensitive_header(AUTHORIZATION, &format!("Basic {encoded}"))
}

fn secret_header(name: HeaderName, prefix: &str, secret: &str) -> Option<Header> {
    if secret.is_empty() {
        return None;
    }
    sensitive_header(name, &format!("{prefix}{secret}"))
}

fn sensitive_header(name: HeaderName, text: &str) -> Option<Header> {
    let mut value = HeaderValue::from_str(text).ok()?;
    value.set_sensitive(true);
    Some((name, value))
}

async fn retrying(client: &HttpClient, call: &Call, url: &Url, headers: &[Header]) -> AppResult<reqwest::Response> {
    let mut failures = 0;
    loop {
        let result = client.proceed(call, url, headers).await;
        let transient = call.is_idempotent()
            && match &result {
                Ok(response) => matches!(response.status().as_u16(), 502..=504),
                Err(err) => is_retryable_exception(call, err),
            };
        let Some(wait) = HTTP_RETRY.retry(failures).filter(|_| transient) else {
            return result;
        };
        tokio::time::sleep(wait).await;
        failures += 1;
    }
}

pub fn hides_unauthorized(response: &reqwest::Response) -> bool {
    response.status() == StatusCode::NOT_FOUND && response.headers().contains_key(WWW_AUTHENTICATE)
}

fn reveal_unauthorized(response: reqwest::Response) -> reqwest::Response {
    if !hides_unauthorized(&response) {
        return response;
    }
    let mut response = Response::from(response);
    *response.status_mut() = StatusCode::UNAUTHORIZED;
    response.into()
}

async fn upload_cookie(client: &HttpClient, call: &Call, url: &Url, headers: &[Header]) -> AppResult<Option<Header>> {
    let is_basic = headers.iter().any(|(name, value)| *name == AUTHORIZATION && value.as_bytes().starts_with(b"Basic "));
    if !is_basic || !call.is_multipart() {
        return Ok(None);
    }
    let probe = Call::post_json(call.path.clone(), Bytes::from_static(PROBE_QUERY.as_bytes()));
    let response = client.proceed(&probe, url, headers).await?;
    let cookies: Vec<&str> = cookies(&response).collect();
    if !cookies.iter().any(|cookie| cookie.starts_with(CSRF_COOKIE)) {
        return Ok(None);
    }
    Ok(sensitive_header(COOKIE, &cookies.join("; ")))
}

fn is_retryable_exception(call: &Call, err: &AppError) -> bool {
    match err.connection_error() {
        Some(ConnectionError::Tls) => false,
        Some(ConnectionError::Timeout) => !call.is_download,
        _ => err.is_network() && !err.is_connect_timeout(),
    }
}

fn is_auth_failure(status: StatusCode) -> bool {
    status == StatusCode::UNAUTHORIZED || status == StatusCode::FORBIDDEN
}

fn expect_success(response: reqwest::Response) -> AppResult<reqwest::Response> {
    let status = response.status();
    if status.is_success() || status.is_redirection() {
        return Ok(response);
    }
    Err(match status.as_u16() {
        401 | 403 => AppError::connection(ConnectionError::Unauthorized, format!("The server answered {status}")),
        404 => AppError::connection(ConnectionError::NotSuwayomi, format!("The server answered {status}")),
        code => AppError::Status(code),
    })
}

pub fn session_cookie(response: &reqwest::Response) -> Option<String> {
    cookies(response).find_map(|cookie| cookie.strip_prefix(SESSION_COOKIE)).filter(|s| !s.is_empty()).map(str::to_owned)
}

pub fn session_header(session: &str) -> Option<Header> {
    secret_header(COOKIE, SESSION_COOKIE, session)
}

fn cookies(response: &reqwest::Response) -> impl Iterator<Item = &str> {
    response.headers().get_all(SET_COOKIE).iter().filter_map(|v| v.to_str().ok()?.split(';').next().map(str::trim))
}

#[cfg(test)]
pub mod tests {
    use std::fmt::Debug;
    use std::future::Future;
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::sync::{mpsc, Arc};
    use std::time::Duration;

    use bytes::Bytes;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::join;
    use tokio::net::{TcpListener, TcpSocket, TcpStream};
    use tokio::task::yield_now;
    use tokio::time::{advance, timeout, Instant};
    use url::Url;

    use reqwest::header::{AUTHORIZATION, COOKIE};

    use super::{
        basic_header, external_client_with, is_retryable_exception, retrying, secret_header, upload_cookie, Call, HttpClient, HttpConfig,
        ANSWER_TIMEOUT, REQUEST_TIMEOUT, SOCKET_TIMEOUT,
    };
    use crate::domain::server::connection_error::ConnectionError;
    use crate::domain::server::model::auth::Auth;
    use crate::domain::server::model::proxy::Proxy;
    use crate::error::{AppError, AppResult};

    #[test]
    fn a_padded_basic_credential_is_sent_and_an_empty_one_is_not() {
        let (name, value) = basic_header("admin", "admin").unwrap();
        assert_eq!((name, value.to_str().unwrap()), (AUTHORIZATION, "Basic YWRtaW46YWRtaW4="));
        assert!(value.is_sensitive());
        assert_eq!(basic_header("a", "").unwrap().1.to_str().unwrap(), "Basic YTo=");
        assert_eq!(basic_header("", "p").unwrap().1.to_str().unwrap(), "Basic OnA=");
        assert!(basic_header("", "").is_none());

        assert!(secret_header(COOKIE, "JSESSIONID=", "").is_none());
        assert!(secret_header(AUTHORIZATION, "Bearer ", "").is_none());
        assert_eq!(secret_header(COOKIE, "JSESSIONID=", "node0abc=").unwrap().1.to_str().unwrap(), "JSESSIONID=node0abc=");
        assert_eq!(secret_header(AUTHORIZATION, "Bearer ", "a.b.c").unwrap().1.to_str().unwrap(), "Bearer a.b.c");
        assert!(secret_header(AUTHORIZATION, "Bearer ", "line\nbreak").is_none());
    }

    async fn redirecting_server(location: impl Fn(u16) -> String + Send + 'static) -> (u16, Arc<AtomicUsize>) {
        let listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
        let port = listener.local_addr().unwrap().port();
        let requests = Arc::new(AtomicUsize::new(0));
        let counted = Arc::clone(&requests);
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                counted.fetch_add(1, Ordering::SeqCst);
                let mut buffer = [0u8; 2048];
                let _ = socket.read(&mut buffer).await;
                let reply = format!("HTTP/1.1 302 Found\r\nLocation: {}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n", location(port));
                let _ = socket.write_all(reply.as_bytes()).await;
            }
        });
        (port, requests)
    }

    #[tokio::test]
    async fn the_external_client_does_not_follow_a_redirect_to_a_local_address() {
        let locations: [fn(u16) -> String; 4] = [
            |port: u16| format!("http://localhost:{port}/next"),
            |port: u16| format!("http://127.0.0.1:{port}/next"),
            |port: u16| format!("http://[::1]:{port}/next"),
            |_: u16| "http://169.254.169.254/latest/meta-data".to_owned(),
        ];
        for location in locations {
            let (port, requests) = redirecting_server(location).await;
            let client = external_client_with(None).unwrap();
            let sent = client.get(format!("http://127.0.0.1:{port}/start")).send().await;
            assert!(sent.unwrap_err().is_redirect());
            assert_eq!(requests.load(Ordering::SeqCst), 1);
        }
    }

    #[tokio::test]
    async fn the_external_client_does_not_connect_to_a_name_of_a_local_address() {
        let (port, requests) = redirecting_server(|port| format!("http://localhost:{port}/")).await;
        let client = external_client_with(None).unwrap();
        assert!(client.get(format!("http://localhost:{port}/")).send().await.is_err());
        assert_eq!(requests.load(Ordering::SeqCst), 0);
    }

    async fn read_head(socket: &mut TcpStream) -> (String, Vec<u8>, usize) {
        let mut received = Vec::new();
        let mut buffer = [0u8; 4096];
        loop {
            let read = socket.read(&mut buffer).await.unwrap();
            assert_ne!(read, 0, "the request ended inside its head");
            received.extend_from_slice(&buffer[..read]);
            if let Some(end) = received.windows(4).position(|w| w == b"\r\n\r\n") {
                let head = String::from_utf8_lossy(&received[..end]).to_ascii_lowercase();
                let length = head
                    .lines()
                    .find_map(|line| line.strip_prefix("content-length: "))
                    .map_or(0, |value| value.trim().parse::<usize>().unwrap());
                received.drain(..end + 4);
                let left = length - received.len();
                return (head, received, left);
            }
        }
    }

    async fn recording_server(replies: Vec<&'static str>) -> (u16, tokio::task::JoinHandle<Vec<(String, Vec<u8>)>>) {
        let listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
        let port = listener.local_addr().unwrap().port();
        let server = tokio::spawn(async move {
            let mut seen = Vec::new();
            for reply in replies {
                let (mut socket, _) = listener.accept().await.unwrap();
                let (head, mut received, left) = read_head(&mut socket).await;
                let start = received.len();
                received.resize(start + left, 0);
                socket.read_exact(&mut received[start..]).await.unwrap();
                let _ = socket.write_all(format!("HTTP/1.1 {reply}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").as_bytes()).await;
                seen.push((head, received));
            }
            seen
        });
        (port, server)
    }

    fn client_of(port: u16) -> (HttpClient, Url) {
        client_with(port, "")
    }

    fn client_with(port: u16, fallback_server: &str) -> (HttpClient, Url) {
        let server_url = Url::parse(&format!("http://127.0.0.1:{port}/")).unwrap();
        let url = server_url.join("api/graphql").unwrap();
        let config = HttpConfig {
            server_url,
            fallback_server: fallback_server.to_owned(),
            proxy: Proxy::NoProxy,
            proxy_host: String::new(),
            proxy_port: 0,
            auth: Auth::None,
        };
        (HttpClient::new(config).unwrap(), url)
    }

    #[tokio::test]
    async fn a_not_found_that_asks_for_a_login_is_unauthorized() {
        let (port, _server) = recording_server(vec!["404 Not Found\r\nWWW-Authenticate: Basic", "404 Not Found"]).await;
        let (client, url) = client_of(port);
        for expected in [401, 404] {
            assert_eq!(client.proceed(&Call::get("api/graphql"), &url, &[]).await.unwrap().status().as_u16(), expected);
        }
    }

    #[tokio::test]
    async fn a_basic_upload_carries_the_cookies_of_the_session_it_opened() {
        let cookies = "200 OK\r\nSet-Cookie: JSESSIONID=node1; Path=/\r\nSet-Cookie: suwayomi-basic-csrf=token; Path=/; HttpOnly";
        let (port, server) = recording_server(vec![cookies, "200 OK"]).await;
        let (client, url) = client_of(port);
        let upload = Call::post_parts("api/graphql", "multipart/form-data; boundary=x".to_owned(), vec![Bytes::from_static(b"x")]);
        let basic = [basic_header("u", "p").unwrap()];

        let (name, value) = upload_cookie(&client, &upload, &url, &basic).await.unwrap().unwrap();
        assert_eq!((name, value.to_str().unwrap()), (COOKIE, "JSESSIONID=node1; suwayomi-basic-csrf=token"));
        assert!(upload_cookie(&client, &upload, &url, &basic).await.unwrap().is_none(), "an older server has no such cookie");
        assert!(server.await.unwrap()[0].0.contains("content-type: application/json"));

        let bearer = [secret_header(AUTHORIZATION, "Bearer ", "t").unwrap()];
        assert!(upload_cookie(&client, &upload, &url, &bearer).await.unwrap().is_none());
        let json = Call::post_parts("api/graphql", "application/json".to_owned(), vec![Bytes::from_static(b"{}")]);
        assert!(upload_cookie(&client, &json, &url, &basic).await.unwrap().is_none());
    }

    #[tokio::test]
    async fn parts_go_out_with_their_length_and_can_be_sent_again() {
        let (port, server) = recording_server(vec!["200 OK"; 2]).await;
        let (client, url) = client_of(port);
        let parts = vec![Bytes::from_static(b"head\r\n"), Bytes::from(vec![7u8; 100_000]), Bytes::from_static(b"\r\ntail")];
        let call = Call::post_parts("api/graphql", "multipart/form-data; boundary=x".to_owned(), parts.clone());
        for _ in 0..2 {
            assert!(client.proceed(&call, &url, &[]).await.unwrap().status().is_success());
        }
        let expected = parts.concat();
        for (head, body) in server.await.unwrap() {
            assert!(head.contains(&format!("content-length: {}", expected.len())), "{head}");
            assert!(!head.contains("transfer-encoding"), "{head}");
            assert!(head.contains("content-type: multipart/form-data; boundary=x"), "{head}");
            assert_eq!(body, expected);
        }
    }

    const ALMOST: Duration = Duration::from_secs(44);
    const PATIENCE: Duration = Duration::from_secs(3600);
    const STEPS: u32 = 16;
    const STEP_BYTES: usize = 4 << 20;
    const STEP_TIME: Duration = Duration::from_secs(50);

    pub fn stop_the_clock() -> mpsc::Sender<()> {
        let (clock, stopped) = mpsc::channel();
        tokio::task::spawn_blocking(move || stopped.recv());
        clock
    }

    pub async fn listen() -> (TcpListener, u16) {
        let socket = TcpSocket::new_v4().unwrap();
        socket.set_recv_buffer_size(256 * 1024).unwrap();
        socket.bind(([127, 0, 0, 1], 0).into()).unwrap();
        let listener = socket.listen(16).unwrap();
        let port = listener.local_addr().unwrap().port();
        (listener, port)
    }

    pub async fn receive(listener: &TcpListener) -> TcpStream {
        let (mut socket, _) = listener.accept().await.unwrap();
        let (_, _, left) = read_head(&mut socket).await;
        socket.read_exact(&mut vec![0u8; left]).await.unwrap();
        yield_now().await;
        socket
    }

    async fn receive_and_stop(listener: &TcpListener, clock: mpsc::Sender<()>) -> TcpStream {
        let socket = receive(listener).await;
        drop(clock);
        socket
    }

    pub async fn next_byte(response: &mut reqwest::Response, socket: &mut TcpStream) {
        let sent = async {
            advance(ALMOST).await;
            socket.write_all(b"x").await.unwrap();
        };
        assert_eq!(join!(response.chunk(), sent).0.unwrap().unwrap(), "x");
    }

    fn upload(bytes: usize) -> Call {
        Call::post_parts("api/graphql", "multipart/form-data; boundary=x".to_owned(), vec![Bytes::from(vec![0u8; bytes])])
    }

    fn every_route(port: u16) -> [(HttpClient, Url); 3] {
        let (server, nobody) = (format!("127.0.0.1:{port}"), "127.0.0.1:0");
        [client_with(port, ""), client_with(port, nobody), client_with(0, &server)]
    }

    async fn time_to_give_up<T: Debug>(work: impl Future<Output = AppResult<T>>) -> Duration {
        let started = Instant::now();
        let err = timeout(PATIENCE, work).await.expect("neither an answer nor a failure").unwrap_err();
        assert_eq!(err.connection_error(), Some(ConnectionError::Timeout), "{err}");
        started.elapsed()
    }

    #[tokio::test(start_paused = true)]
    async fn an_upload_lasts_as_long_as_its_bytes_keep_moving() {
        let _clock = stop_the_clock();
        let (listener, port) = listen().await;
        let call = upload(STEP_BYTES * STEPS as usize);
        for (client, url) in every_route(port) {
            let started = Instant::now();
            let sent = async { client.proceed(&call, &url, &[]).await.unwrap() };
            let served = async {
                let (mut socket, _) = listener.accept().await.unwrap();
                let (_, _, mut left) = read_head(&mut socket).await;
                let mut buffer = vec![0u8; STEP_BYTES];
                while left > 0 {
                    let step = left.min(STEP_BYTES);
                    socket.read_exact(&mut buffer[..step]).await.unwrap();
                    left -= step;
                    advance(STEP_TIME).await;
                }
                socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await.unwrap();
                socket
            };
            assert!(join!(sent, served).0.status().is_success());
            assert_eq!(started.elapsed(), STEP_TIME * STEPS);
        }
    }

    #[tokio::test(start_paused = true)]
    async fn an_upload_that_stops_moving_is_a_timeout_and_not_sent_on() {
        let (listener, port) = listen().await;
        let call = upload(STEP_BYTES * STEPS as usize);
        for (client, url) in every_route(port) {
            let clock = stop_the_clock();
            let served = async {
                let (mut socket, _) = listener.accept().await.unwrap();
                let (_, _, left) = read_head(&mut socket).await;
                drop(clock);
                (socket, left)
            };
            let (waited, (mut socket, left)) = join!(time_to_give_up(client.proceed(&call, &url, &[])), served);
            assert!(waited >= ANSWER_TIMEOUT, "{waited:?}");
            assert!(socket.read_exact(&mut vec![0u8; left]).await.is_err());
        }
    }

    #[tokio::test(start_paused = true)]
    async fn a_download_lasts_as_long_as_its_bytes_keep_moving() {
        let _clock = stop_the_clock();
        let (listener, port) = listen().await;
        let (client, url) = client_of(port);
        let call = Call::download("backup");
        let sent = async { client.proceed(&call, &url, &[]).await.unwrap() };
        let served = async {
            let mut socket = receive(&listener).await;
            advance(ALMOST).await;
            socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 3\r\n\r\n").await.unwrap();
            socket
        };
        let (mut response, mut socket) = join!(sent, served);
        assert_eq!(response.content_length(), Some(3));
        for _ in 0..3 {
            next_byte(&mut response, &mut socket).await;
        }
    }

    #[tokio::test(start_paused = true)]
    async fn a_download_that_timed_out_is_not_asked_for_again() {
        let clock = stop_the_clock();
        let (listener, port) = listen().await;
        let (client, url) = client_of(port);
        let call = Call::download("backup");
        let (waited, _socket) = join!(time_to_give_up(retrying(&client, &call, &url, &[])), receive_and_stop(&listener, clock));
        assert_eq!(waited, SOCKET_TIMEOUT);

        let failed = |kind| AppError::connection(kind, "x");
        assert!(is_retryable_exception(&call, &failed(ConnectionError::Unreachable)));
        assert!(is_retryable_exception(&Call::get("page"), &failed(ConnectionError::Timeout)));
    }

    #[tokio::test(start_paused = true)]
    async fn each_kind_of_request_has_its_limits() {
        let (listener, port) = listen().await;
        let (client, url) = client_of(port);
        let cases = [
            (upload(1), ANSWER_TIMEOUT, ANSWER_TIMEOUT),
            (Call::download("backup"), SOCKET_TIMEOUT, SOCKET_TIMEOUT),
            (Call::get("page"), SOCKET_TIMEOUT, REQUEST_TIMEOUT - ALMOST),
            (Call::post_json("api/graphql", Bytes::from_static(b"{}")), SOCKET_TIMEOUT, REQUEST_TIMEOUT - ALMOST),
            (Call::post_form("login.html", Vec::new()), SOCKET_TIMEOUT, REQUEST_TIMEOUT - ALMOST),
        ];
        for (call, before_the_answer, after_a_byte_of_it) in cases {
            let clock = stop_the_clock();
            let (waited, _socket) = join!(time_to_give_up(client.proceed(&call, &url, &[])), receive_and_stop(&listener, clock));
            assert_eq!(waited, before_the_answer, "{call:?}");

            let clock = stop_the_clock();
            let sent = async { client.proceed(&call, &url, &[]).await.unwrap() };
            let served = async {
                let mut socket = receive(&listener).await;
                socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n").await.unwrap();
                socket
            };
            let (mut response, mut socket) = join!(sent, served);
            next_byte(&mut response, &mut socket).await;
            drop(clock);
            let waited = time_to_give_up(async { Ok(response.chunk().await?) }).await;
            assert_eq!(waited, after_a_byte_of_it, "{call:?}");
        }
    }

    #[cfg(target_os = "linux")]
    fn user_timeout(client: std::net::SocketAddr) -> i32 {
        use std::os::fd::{AsRawFd, BorrowedFd};

        let socket = std::fs::read_dir("/proc/self/fd")
            .unwrap()
            .filter_map(|entry| entry.ok()?.file_name().to_str()?.parse().ok())
            .filter_map(|fd| unsafe { BorrowedFd::borrow_raw(fd) }.try_clone_to_owned().ok())
            .map(std::net::TcpStream::from)
            .find(|socket| socket.local_addr().is_ok_and(|address| address == client))
            .expect("the client's socket is not open");
        let (mut millis, mut size) = (-1, size_of::<i32>() as libc::socklen_t);
        let read = unsafe {
            libc::getsockopt(socket.as_raw_fd(), libc::IPPROTO_TCP, libc::TCP_USER_TIMEOUT, (&raw mut millis).cast(), &raw mut size)
        };
        assert_eq!(read, 0);
        millis
    }

    #[cfg(target_os = "linux")]
    #[tokio::test]
    async fn the_system_leaves_only_long_calls_to_these_limits() {
        let (listener, port) = listen().await;
        let (client, url) = client_of(port);
        for (call, limit) in [(upload(1), 0), (Call::get("page"), 30_000)] {
            let served = async {
                let (_socket, address) = listener.accept().await.unwrap();
                user_timeout(address)
            };
            assert_eq!(join!(client.proceed(&call, &url, &[]), served).1, limit, "{call:?}");
        }
    }
}
