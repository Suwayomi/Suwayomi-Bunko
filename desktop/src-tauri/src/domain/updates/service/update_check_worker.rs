use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;

use crate::core::blocking::blocking_result;
use crate::core::line_file::{LineCodec, LineFile};
use crate::core::once::StartOnce;
use crate::core::time::{now_unix_secs, times, HOUR, SECOND, WEEK};
use crate::domain::updates::interactor::update_checker::{Update, UpdateChecker};
use crate::events::{AppUpdateFound, Hub};

const INTERVAL: Duration = WEEK;
const FIRST_CHECK: Duration = times(SECOND, 20);
const IDLE: Duration = HOUR;
const RETRY: Duration = times(HOUR, 3);

pub struct UpdateCheckWorker {
    update_checker: Arc<UpdateChecker>,
    events: Arc<Hub>,
    checked_file: Arc<LineFile<CheckedAt>>,
    started: StartOnce,
}

impl UpdateCheckWorker {
    pub fn new(update_checker: Arc<UpdateChecker>, events: Arc<Hub>, checked_file: PathBuf) -> Self {
        Self { update_checker, events, checked_file: Arc::new(LineFile::new(checked_file)), started: StartOnce::default() }
    }

    pub fn setup_task(self: &Arc<Self>) {
        if self.started.claim().is_none() {
            return;
        }
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            let file = Arc::clone(&this.checked_file);
            let mut checked_at = blocking_result(move || file.load::<Vec<i64>>())
                .await
                .unwrap_or_else(|err| {
                    tracing::warn!("The last update check is unreadable: {err}");
                    Vec::new()
                })
                .pop();
            let mut wait = FIRST_CHECK;
            loop {
                tokio::time::sleep(wait).await;
                wait = this.do_work(&mut checked_at).await;
            }
        });
    }

    async fn do_work(&self, checked_at: &mut Option<i64>) -> Duration {
        let due = checked_at.map_or(0, |at| at.saturating_add(i64::try_from(INTERVAL.as_secs()).unwrap_or(i64::MAX)));
        let now = now_unix_secs();
        if now < due {
            return IDLE.min(Duration::from_secs((due - now).unsigned_abs()));
        }
        match self.update_checker.r#await(false).await {
            Err(_) => RETRY,
            Ok(None) => IDLE,
            Ok(Some(update)) => {
                if let Update::UpdateFound { release } = update {
                    self.events.publish(AppUpdateFound { release });
                }
                *checked_at = Some(now);
                let file = Arc::clone(&self.checked_file);
                if let Err(err) = blocking_result(move || file.save([now])).await {
                    tracing::warn!("Could not note the update check: {err}");
                }
                IDLE
            }
        }
    }
}

struct CheckedAt;

impl LineCodec for CheckedAt {
    type Entry = i64;
    type Ref<'a> = i64;

    fn encode(at: i64) -> String {
        at.to_string()
    }

    fn decode(line: &str) -> Option<i64> {
        line.trim().parse().ok()
    }
}
