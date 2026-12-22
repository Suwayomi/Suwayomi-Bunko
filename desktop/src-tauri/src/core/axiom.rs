use std::time::Duration;

use crate::core::time::SECOND;

pub const DISPLAY_HZ: u32 = 60;

pub const MAX_TEXTURE_SIDE: u64 = 8192;

pub const DISCORD_ACTIVITY_WINDOW: Duration = crate::core::time::times(SECOND, 20);
pub const DISCORD_ACTIVITY_UPDATES: u32 = 5;

pub const SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS: f64 = 6.0;

pub const SUWAYOMI_PORTS: [i32; 2] = [1, 65_535];

pub const SUWAYOMI_SOURCES_IN_PARALLEL: [i32; 2] = [1, 20];

pub const SUWAYOMI_COUNTS: [i32; 2] = [0, i32::MAX];
