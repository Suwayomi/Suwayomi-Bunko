use std::time::Duration;

use chrono::Utc;

pub const SECOND: Duration = Duration::from_secs(1);
pub const MINUTE: Duration = times(SECOND, 60);
pub const HOUR: Duration = times(MINUTE, 60);
pub const DAY: Duration = times(HOUR, 24);
pub const WEEK: Duration = times(DAY, 7);
pub const YEAR: Duration = times(DAY, 365);

pub const fn times(span: Duration, n: u32) -> Duration {
    span.saturating_mul(n)
}

pub const fn share(span: Duration, parts: u32) -> Duration {
    match span.checked_div(parts) {
        Some(part) => part,
        None => Duration::ZERO,
    }
}

pub const fn millis(span: Duration) -> i64 {
    let ms = span.as_millis();
    if ms > i64::MAX as u128 {
        i64::MAX
    } else {
        ms as i64
    }
}

pub fn now_millis() -> i64 {
    Utc::now().timestamp_millis()
}

pub fn now_unix_secs() -> i64 {
    Utc::now().timestamp()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_units_are_built_from_the_second() {
        assert_eq!(HOUR, Duration::from_secs(3_600));
        assert_eq!(WEEK, Duration::from_secs(604_800));
        assert_eq!(millis(DAY), 86_400_000);
        assert_eq!(millis(Duration::MAX), i64::MAX);
        assert_eq!(times(Duration::MAX, 2), Duration::MAX);
        assert_eq!(share(SECOND, 4), Duration::from_millis(250));
        assert_eq!(share(SECOND, 0), Duration::ZERO);
    }

    #[test]
    fn the_clock_reads_the_same_instant_in_both_units() {
        let (secs, ms) = (now_unix_secs(), now_millis());
        assert!((ms / 1_000 - secs).abs() <= 1);
    }
}
