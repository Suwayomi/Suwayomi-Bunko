use std::collections::HashMap;
use std::sync::Arc;
use std::time::Duration;

use tokio::sync::{watch, Mutex};
use tokio::time::{sleep, sleep_until, Instant};

use super::ani_list_covers::{self, CoverLookup};
use super::model::discord_payloads::{Activity, ReadingActivity};
use super::presence_activity::{presence_activity, PresenceOptions};
use super::service::discord_preferences::{DiscordPreferences, DiscordSettings};
use crate::core::blocking::blocking;
use crate::core::cadence::{ANILIST_COVER_RETRY, DISCORD_RECONNECT, DISCORD_SEND_GAP};
use crate::core::locale::{Text, UiText};
use crate::core::once::StartOnce;
use crate::core::time::now_millis;
use crate::domain::server::http_client::ExternalHttp;
use crate::platform::discord_ipc::DiscordIpc;

const APPLICATION_ID: &str = "1573027689168896120";
const BACKGROUND_GRACE: Duration = Duration::from_secs(30);
const STABLE_SESSION: Duration = Duration::from_secs(60);
const CLEAR_LINGER: Duration = Duration::from_secs(6);

enum Cover {
    Known(Option<String>),
    Failed(Instant),
}

enum SessionEnd {
    Hidden,
    Dropped,
}

struct Changes {
    preferences: watch::Receiver<DiscordSettings>,
    in_use: watch::Receiver<bool>,
    reading: watch::Receiver<Option<ReadingActivity>>,
    language: watch::Receiver<String>,
}

impl Changes {
    async fn next(&mut self) -> bool {
        tokio::select! {
            r = self.preferences.changed() => r.is_ok(),
            r = self.in_use.changed() => r.is_ok(),
            r = self.reading.changed() => r.is_ok(),
            r = self.language.changed() => r.is_ok(),
        }
    }
}

pub struct DiscordPresence {
    preferences: Arc<DiscordPreferences>,
    external_http: Arc<ExternalHttp>,
    reading: watch::Sender<Option<ReadingActivity>>,
    foreground: watch::Sender<bool>,
    in_use: watch::Sender<bool>,
    ui_text: Arc<UiText>,
    covers: Mutex<HashMap<i64, Cover>>,
    started: StartOnce,
}

impl DiscordPresence {
    pub fn new(preferences: Arc<DiscordPreferences>, ui_text: Arc<UiText>, external_http: Arc<ExternalHttp>) -> Self {
        Self {
            preferences,
            external_http,
            reading: watch::Sender::new(None),
            foreground: watch::Sender::new(true),
            in_use: watch::Sender::new(true),
            ui_text,
            covers: Mutex::new(HashMap::new()),
            started: StartOnce::default(),
        }
    }

    pub fn set_reading(&self, activity: Option<ReadingActivity>) {
        self.reading.send_if_modified(|current| {
            let changed = *current != activity;
            *current = activity;
            changed
        });
    }

    pub fn set_foreground(&self, foreground: bool) {
        self.foreground.send_if_modified(|current| std::mem::replace(current, foreground) != foreground);
    }

    pub fn start(self: &Arc<Self>) {
        if self.started.claim().is_none() {
            return;
        }
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move { this.track_use().await });
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move { this.run().await });
    }

    async fn track_use(&self) {
        let mut foreground = self.foreground.subscribe();
        loop {
            if *foreground.borrow_and_update() {
                self.in_use.send_if_modified(|v| !std::mem::replace(v, true));
            } else {
                tokio::select! {
                    () = sleep(BACKGROUND_GRACE) => {
                        self.in_use.send_if_modified(|v| std::mem::replace(v, false));
                    }
                    r = foreground.changed() => {
                        if r.is_err() {
                            return;
                        }
                        continue;
                    }
                }
            }
            if foreground.changed().await.is_err() {
                return;
            }
        }
    }

    fn shown(&self) -> bool {
        let settings = self.preferences.get();
        settings.enabled && !settings.incognito && *self.in_use.borrow()
    }

    fn changes(&self) -> Changes {
        Changes {
            preferences: self.preferences.subscribe(),
            in_use: self.in_use.subscribe(),
            reading: self.reading.subscribe(),
            language: self.ui_text.subscribe(),
        }
    }

    async fn run(&self) {
        let mut changes = self.changes();
        let mut failures = 0;
        loop {
            while !self.shown() {
                if !changes.next().await {
                    return;
                }
            }
            let started = Instant::now();
            let end = match DiscordIpc::connect(APPLICATION_ID).await {
                Ok(ipc) => {
                    tracing::info!("Discord: connected");
                    self.session(ipc, &mut changes).await
                }
                Err(err) => {
                    tracing::debug!("Discord unreachable: {err}");
                    SessionEnd::Dropped
                }
            };
            if matches!(end, SessionEnd::Hidden) || started.elapsed() > STABLE_SESSION {
                failures = 0;
            }
            if matches!(end, SessionEnd::Hidden) {
                continue;
            }
            let deadline = Instant::now() + DISCORD_RECONNECT.jittered(failures);
            failures = failures.saturating_add(1);
            loop {
                tokio::select! {
                    () = sleep_until(deadline) => break,
                    alive = changes.next() => {
                        if !alive {
                            return;
                        }
                        if !self.shown() {
                            break;
                        }
                    }
                }
            }
        }
    }

    async fn session(&self, mut ipc: DiscordIpc, changes: &mut Changes) -> SessionEnd {
        let since = now_millis();
        let mut sent: Option<Activity> = None;
        let mut last_sent: Option<Instant> = None;
        loop {
            if !self.shown() {
                if sent.take().is_some() {
                    if let Err(err) = ipc.set_activity::<Activity>(None).await {
                        tracing::info!("Discord: clearing the presence failed: {err}");
                        return SessionEnd::Dropped;
                    }
                }
                let deadline = Instant::now() + CLEAR_LINGER;
                let back = loop {
                    tokio::select! {
                        () = sleep_until(deadline) => break false,
                        alive = changes.next() => {
                            if !alive {
                                break false;
                            }
                            if self.shown() {
                                break true;
                            }
                        }
                        frame = ipc.next() => {
                            if frame.is_err() {
                                return SessionEnd::Hidden;
                            }
                        }
                    }
                };
                if back {
                    continue;
                }
                ipc.close().await;
                tracing::info!("Discord: closed");
                return SessionEnd::Hidden;
            }
            if let Some(at) = last_sent.filter(|at| at.elapsed() < DISCORD_SEND_GAP) {
                sleep_until(at + DISCORD_SEND_GAP).await;
            }
            let activity = self.activity(since).await;
            if sent.as_ref() != Some(&activity) {
                if let Err(err) = ipc.set_activity(Some(&activity)).await {
                    tracing::info!("Discord: setting the presence failed: {err}");
                    return SessionEnd::Dropped;
                }
                last_sent = Some(Instant::now());
                sent = Some(activity);
            }
            tokio::select! {
                alive = changes.next() => {
                    if !alive {
                        ipc.close().await;
                        return SessionEnd::Hidden;
                    }
                }
                frame = ipc.next() => {
                    if let Err(err) = frame {
                        tracing::info!("Discord: connection lost: {err}");
                        return SessionEnd::Dropped;
                    }
                }
            }
        }
    }

    async fn activity(&self, since: i64) -> Activity {
        let settings = self.preferences.get();
        let ui_text = Arc::clone(&self.ui_text);
        let text = blocking(move || ui_text.text()).await.unwrap_or_else(|_| Text::english());
        let reading = self.reading.borrow().clone();
        let cover = match &reading {
            Some(reading) if settings.show_cover => self.cover(reading).await,
            _ => None,
        };
        let options = PresenceOptions { show_chapter: settings.show_chapter, show_timestamp: settings.show_timestamp };
        presence_activity(reading.as_ref(), cover, since, &text, options)
    }

    async fn cover(&self, reading: &ReadingActivity) -> Option<String> {
        match self.covers.lock().await.get(&reading.manga_id) {
            Some(Cover::Known(url)) => return url.clone(),
            Some(Cover::Failed(at)) if at.elapsed() < ANILIST_COVER_RETRY => return None,
            _ => {}
        }
        let found = match self.external_http.client() {
            Ok(client) => ani_list_covers::lookup(&client, &reading.manga_title).await,
            Err(err) => CoverLookup::Failed(err),
        };
        let (cover, url) = match found {
            CoverLookup::Found(url) => (Cover::Known(Some(url.clone())), Some(url)),
            CoverLookup::NotFound => (Cover::Known(None), None),
            CoverLookup::Failed(err) => {
                tracing::info!("AniList cover lookup failed: {err}");
                (Cover::Failed(Instant::now()), None)
            }
        };
        self.covers.lock().await.insert(reading.manga_id, cover);
        url
    }
}
