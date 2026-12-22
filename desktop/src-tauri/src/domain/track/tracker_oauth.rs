use std::sync::{Arc, Mutex, PoisonError};
use std::time::{Duration, Instant};

use serde::Serialize;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use tokio::task::AbortHandle;

use crate::core::blocking::blocking;
use crate::core::budget::MAX_LOCAL_MESSAGE_BYTES;
use crate::core::locale::{Text, UiText};
use crate::core::time::{times, MINUTE};
use crate::domain::track::interactor::tracking::Tracking;
use crate::domain::track::model::tracking::Tracker;
use crate::domain::track::tracker_oauth_state::{auth_url_with_state, loopback_redirect, parse_oauth_state, OAuthState, TRACKER_OAUTH_PATH};
use crate::error::{AppError, AppResult};
use crate::events::Hub;

const LIFETIME: Duration = times(MINUTE, 10);
const READ_TIMEOUT: Duration = Duration::from_secs(10);
const CALLBACK_PATH: &str = "/tracker-oauth/callback";

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
#[serde(tag = "result")]
pub enum TrackerOAuthResult {
    LoggedIn { tracker_name: String },
    Failed { tracker_name: String, message: Option<String> },
    Expired { tracker_name: String },
}

struct Pending {
    state: OAuthState,
    expires_at: Instant,
    listener: AbortHandle,
}

pub struct TrackerOAuth {
    tracking: Arc<Tracking>,
    ui_text: Arc<UiText>,
    events: Arc<Hub>,
    pending: Mutex<Option<Pending>>,
}

impl TrackerOAuth {
    pub fn new(tracking: Arc<Tracking>, ui_text: Arc<UiText>, events: Arc<Hub>) -> Self {
        Self { tracking, ui_text, events, pending: Mutex::new(None) }
    }

    pub async fn begin(self: &Arc<Self>, tracker: &Tracker) -> AppResult<Option<String>> {
        let Some(auth_url) = tracker.auth_url.as_deref().filter(|url| !url.trim().is_empty()) else {
            return Ok(None);
        };
        let listener = TcpListener::bind(("127.0.0.1", 0)).await.map_err(|err| AppError::Platform(format!("Couldn't wait for the sign-in: {err}")))?;
        let port = listener.local_addr().map_err(|err| AppError::Platform(err.to_string()))?.port();
        let state = OAuthState { redirect_url: loopback_redirect(port), tracker_id: tracker.id, tracker_name: tracker.name.clone(), nonce: new_nonce()? };
        let url = auth_url_with_state(auth_url, &state);
        let this = Arc::clone(self);
        let task = tauri::async_runtime::spawn(async move { this.serve(listener).await });
        let previous = self.lock().replace(Pending { state, expires_at: Instant::now() + LIFETIME, listener: task.inner().abort_handle() });
        if let Some(previous) = previous {
            previous.listener.abort();
        }
        Ok(Some(url))
    }

    fn lock(&self) -> std::sync::MutexGuard<'_, Option<Pending>> {
        self.pending.lock().unwrap_or_else(PoisonError::into_inner)
    }

    async fn serve(self: Arc<Self>, listener: TcpListener) {
        let deadline = tokio::time::Instant::now() + LIFETIME;
        loop {
            let accepted = tokio::time::timeout_at(deadline, listener.accept()).await;
            let Ok(Ok((stream, _))) = accepted else { return };
            if self.answer(stream).await {
                return;
            }
        }
    }

    async fn answer(&self, mut stream: TcpStream) -> bool {
        let Ok(Some(request)) = tokio::time::timeout(READ_TIMEOUT, read_request(&mut stream)).await.unwrap_or(Ok(None)) else {
            return false;
        };
        let ui_text = Arc::clone(&self.ui_text);
        let text = blocking(move || ui_text.text()).await.unwrap_or_else(|_| Text::english());
        let (status, content_type, body, done) = match (request.method.as_str(), request.path.as_str()) {
            ("GET", path) if path == TRACKER_OAUTH_PATH || path.starts_with(&format!("{TRACKER_OAUTH_PATH}?")) => {
                ("200 OK", "text/html; charset=utf-8", callback_page(&text), false)
            }
            ("POST", CALLBACK_PATH) => {
                let uri = String::from_utf8_lossy(&request.body).trim().to_owned();
                match self.handle_callback(&uri, &text).await {
                    Some(said) => ("200 OK", "text/plain; charset=utf-8", said, true),
                    None => ("400 Bad Request", "text/plain; charset=utf-8", text.get("This sign-in isn't the one Bunko is waiting for."), false),
                }
            }
            _ => ("404 Not Found", "text/plain; charset=utf-8", String::new(), false),
        };
        let head = format!(
            "HTTP/1.1 {status}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n",
            body.len()
        );
        let _ = stream.write_all(head.as_bytes()).await;
        let _ = stream.write_all(body.as_bytes()).await;
        let _ = stream.shutdown().await;
        done
    }

    async fn handle_callback(&self, uri: &str, text: &Text) -> Option<String> {
        let redirect = self.lock().as_ref()?.state.redirect_url.clone();
        let state = parse_oauth_state(uri, &redirect)?;
        let current = {
            let mut pending = self.lock();
            match pending.as_ref() {
                Some(current) if Instant::now() >= current.expires_at => {
                    pending.take();
                    None
                }
                Some(current) if current.state != state => return None,
                Some(_) => pending.take(),
                None => None,
            }
        };
        if current.is_none() {
            self.events.publish(TrackerOAuthResult::Expired { tracker_name: state.tracker_name.clone() });
            return Some(text.fill("The sign-in to {name} took too long. Start it again in Bunko.", &[("name", &state.tracker_name)]));
        }
        let name = state.tracker_name.clone();
        let (result, said) = match self.tracking.login_oauth(state.tracker_id, uri.to_owned()).await {
            Ok(true) => (
                TrackerOAuthResult::LoggedIn { tracker_name: name.clone() },
                text.fill("Signed in to {name}. You can close this tab and go back to Bunko.", &[("name", &name)]),
            ),
            Ok(false) => (TrackerOAuthResult::Failed { tracker_name: name.clone(), message: None }, text.fill("Couldn't sign in to {name}.", &[("name", &name)])),
            Err(err) => {
                let message = err.to_string();
                let said = text.fill("Couldn't sign in to {name}: {message}", &[("name", &name), ("message", &message)]);
                (TrackerOAuthResult::Failed { tracker_name: name.clone(), message: Some(message) }, said)
            }
        };
        self.events.publish(result);
        Some(said)
    }
}

fn new_nonce() -> AppResult<String> {
    let mut bytes = [0u8; 24];
    getrandom::fill(&mut bytes).map_err(|err| AppError::Platform(format!("No randomness for the sign-in: {err}")))?;
    Ok(hex::encode(bytes))
}

struct Request {
    method: String,
    path: String,
    body: Vec<u8>,
}

async fn read_request(stream: &mut TcpStream) -> std::io::Result<Option<Request>> {
    let mut buffer = Vec::with_capacity(4096);
    let mut chunk = [0u8; 4096];
    let head_end = loop {
        if let Some(at) = buffer.windows(4).position(|w| w == b"\r\n\r\n") {
            break at + 4;
        }
        if buffer.len() > MAX_LOCAL_MESSAGE_BYTES {
            return Ok(None);
        }
        let read = stream.read(&mut chunk).await?;
        if read == 0 {
            return Ok(None);
        }
        buffer.extend_from_slice(&chunk[..read]);
    };
    let head = String::from_utf8_lossy(&buffer[..head_end]).into_owned();
    let mut lines = head.split("\r\n");
    let mut request_line = lines.next().unwrap_or_default().split(' ');
    let method = request_line.next().unwrap_or_default().to_owned();
    let path = request_line.next().unwrap_or_default().to_owned();
    let length = lines
        .filter_map(|line| line.split_once(':'))
        .find(|(name, _)| name.trim().eq_ignore_ascii_case("content-length"))
        .and_then(|(_, value)| value.trim().parse::<usize>().ok())
        .unwrap_or(0);
    if length > MAX_LOCAL_MESSAGE_BYTES {
        return Ok(None);
    }
    let mut body = buffer[head_end..].to_vec();
    while body.len() < length {
        let read = stream.read(&mut chunk).await?;
        if read == 0 {
            break;
        }
        body.extend_from_slice(&chunk[..read]);
    }
    body.truncate(length);
    Ok(Some(Request { method, path, body }))
}

fn callback_page(text: &Text) -> String {
    CALLBACK_PAGE
        .replace("{lang}", &escape_html(text.code()))
        .replace("{signing_in}", &escape_html(&text.get("Signing in…")))
        .replace("{gone}", &escape_html(&text.get("Bunko isn't waiting for this sign-in any more.")))
}

fn escape_html(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for c in raw.chars() {
        match c {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&#39;"),
            c => out.push(c),
        }
    }
    out
}

const CALLBACK_PAGE: &str = r#"<!doctype html>
<html lang="{lang}">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Bunko</title>
<style>body{font:16px system-ui,sans-serif;display:grid;place-items:center;min-height:90vh;margin:0;color:#1b1b1f;background:#fbf8fd}@media(prefers-color-scheme:dark){body{color:#e4e1e6;background:#1b1b1f}}</style>
</head>
<body><p id="m" data-gone="{gone}">{signing_in}</p>
<script>
const m = document.getElementById("m");
fetch("/tracker-oauth/callback", { method: "POST", body: location.href })
  .then((r) => r.text())
  .then((t) => { m.textContent = t; history.replaceState(null, "", "/tracker-oauth"); })
  .catch(() => { m.textContent = m.dataset.gone; });
</script>
</body>
</html>
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_callback_page_is_filled_in_the_ui_language() {
        let page = callback_page(&Text::english());
        assert!(page.contains(r#"<html lang="en">"#));
        assert!(page.contains(">Signing in…</p>"));
        assert!(page.contains(r#"data-gone="Bunko isn&#39;t waiting for this sign-in any more.""#));
        assert!(!page.contains("{lang}") && !page.contains("{gone}") && !page.contains("{signing_in}"));
    }

    #[test]
    fn page_text_is_escaped() {
        assert_eq!(escape_html(r#"<b class="x">Tom & 'Jerry'</b>"#), "&lt;b class=&quot;x&quot;&gt;Tom &amp; &#39;Jerry&#39;&lt;/b&gt;");
    }
}
