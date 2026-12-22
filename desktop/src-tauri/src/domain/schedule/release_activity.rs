use std::time::Duration;

use crate::core::time::{millis, times, DAY};

const QUIET_AFTER: Duration = times(DAY, 30);
pub const DAY_MS: i64 = millis(DAY);
pub const QUIET_AFTER_MS: i64 = millis(QUIET_AFTER);
