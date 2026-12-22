use std::time::Duration;

use crate::core::axiom::{DISCORD_ACTIVITY_UPDATES, DISCORD_ACTIVITY_WINDOW, DISPLAY_HZ};
use crate::core::time::{share, times, MINUTE, SECOND};

pub const FRAME: Duration = share(SECOND, DISPLAY_HZ);

pub const DISCORD_SEND_GAP: Duration = share(DISCORD_ACTIVITY_WINDOW, DISCORD_ACTIVITY_UPDATES);

pub const ANILIST_COVER_RETRY: Duration = times(MINUTE, 10);

pub const GRAPHQL_RETRY: Backoff = Backoff { first: share(SECOND, 2), cap: SECOND, spread: 0 };

pub const HTTP_RETRY: Backoff = Backoff { first: times(SECOND, 2), cap: times(SECOND, 4), spread: 8 };

pub const OFFLINE_PAGE_RETRY: Backoff = Backoff { first: SECOND, cap: times(SECOND, 2), spread: 0 };

pub const RECONNECT: Backoff = Backoff { first: SECOND, cap: times(SECOND, 20), spread: 5 };

pub const PROGRESS_SAVE_GAP: Duration = SECOND;

pub const EXIT_FLUSH_GRACE: Duration = SECOND;

pub const PROGRESS_SAVE_LATEST: Duration = times(SECOND, 5);

pub const PROGRESS_RETRY: Backoff = Backoff { first: times(SECOND, 5), cap: MINUTE, spread: 0 };

pub const DISCORD_RECONNECT: Backoff = Backoff { first: times(SECOND, 5), cap: times(MINUTE, 5), spread: 4 };

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Backoff {
    pub first: Duration,
    pub cap: Duration,
    pub spread: u32,
}

impl Backoff {
    fn doublings(self) -> u32 {
        let ratio = self.cap.as_nanos().div_ceil(self.first.as_nanos().max(1));
        ratio.max(1).next_power_of_two().ilog2()
    }

    pub fn attempts(self) -> u32 {
        self.doublings() + 1
    }

    pub fn until_cap(self) -> Duration {
        (0..self.doublings()).map(|failures| self.delay(failures)).fold(Duration::ZERO, Duration::saturating_add)
    }

    pub fn delay(self, failures: u32) -> Duration {
        (0..failures.min(self.doublings())).fold(self.first, |wait, _| wait.saturating_mul(2)).min(self.cap)
    }

    pub fn jittered(self, failures: u32) -> Duration {
        let wait = self.delay(failures);
        wait.saturating_add(jitter(share(wait, self.spread)))
    }

    pub fn retry(self, failures: u32) -> Option<Duration> {
        (failures < self.attempts()).then(|| self.jittered(failures))
    }
}

fn jitter(up_to: Duration) -> Duration {
    let span = u64::try_from(up_to.as_nanos()).unwrap_or(u64::MAX);
    if span == 0 {
        return Duration::ZERO;
    }
    let mut bytes = [0u8; 8];
    let roll = match getrandom::fill(&mut bytes) {
        Ok(()) => u64::from_le_bytes(bytes) % span,
        Err(_) => span / 2,
    };
    Duration::from_nanos(roll)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn waits(policy: Backoff, n: u32) -> Vec<u64> {
        (0..n).map(|f| u64::try_from(policy.delay(f).as_millis()).unwrap()).collect()
    }

    #[test]
    fn a_frame_is_one_refresh_and_discord_gets_its_rate() {
        assert_eq!(FRAME * DISPLAY_HZ, Duration::from_nanos(999_999_960));
        assert_eq!(DISCORD_SEND_GAP, Duration::from_secs(4));
        assert!(DISCORD_SEND_GAP * DISCORD_ACTIVITY_UPDATES <= DISCORD_ACTIVITY_WINDOW);
    }

    #[test]
    fn waits_double_from_the_first_and_stop_at_the_cap() {
        assert_eq!(waits(RECONNECT, 8), [1_000, 2_000, 4_000, 8_000, 16_000, 20_000, 20_000, 20_000]);
        assert_eq!(waits(PROGRESS_RETRY, 6), [5_000, 10_000, 20_000, 40_000, 60_000, 60_000]);
        assert_eq!(waits(DISCORD_RECONNECT, 8)[6..], [300_000, 300_000]);
        assert_eq!(RECONNECT.delay(u32::MAX), RECONNECT.cap);
        let tiny = Backoff { first: Duration::from_nanos(1), cap: Duration::MAX, spread: 0 };
        assert_eq!(tiny.delay(200), Duration::MAX);
    }

    #[test]
    fn a_policy_retries_until_its_wait_first_reaches_the_cap() {
        assert_eq!(waits(GRAPHQL_RETRY, GRAPHQL_RETRY.attempts()), [500, 1_000]);
        assert_eq!(waits(HTTP_RETRY, HTTP_RETRY.attempts()), [2_000, 4_000]);
        assert_eq!(waits(OFFLINE_PAGE_RETRY, OFFLINE_PAGE_RETRY.attempts()), [1_000, 2_000]);
        assert_eq!(RECONNECT.attempts(), 6);
        assert_eq!(RECONNECT.until_cap(), times(SECOND, 31));
        assert_eq!(GRAPHQL_RETRY.until_cap(), share(SECOND, 2));
        assert!(OFFLINE_PAGE_RETRY.retry(1).is_some());
        assert_eq!(OFFLINE_PAGE_RETRY.retry(2), None);
        let flat = Backoff { first: SECOND, cap: SECOND, spread: 0 };
        assert_eq!(flat.attempts(), 1);
        let under = Backoff { first: SECOND, cap: Duration::ZERO, spread: 0 };
        assert_eq!((under.attempts(), under.delay(0)), (1, Duration::ZERO));
    }

    #[test]
    fn jitter_stays_inside_its_share() {
        assert_eq!(jitter(Duration::ZERO), Duration::ZERO);
        assert_eq!(GRAPHQL_RETRY.jittered(1), SECOND);
        for failures in 0..8 {
            let (low, wait) = (RECONNECT.delay(failures), RECONNECT.jittered(failures));
            assert!(wait >= low && wait < low + share(low, RECONNECT.spread), "{wait:?} for {low:?}");
        }
        let rolls: std::collections::BTreeSet<Duration> = (0..32).map(|_| jitter(SECOND)).collect();
        assert!(rolls.len() > 1);
        assert!(rolls.iter().all(|r| *r < SECOND));
    }
}
