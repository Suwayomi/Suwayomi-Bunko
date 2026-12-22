use serde::Serialize;

use crate::domain::manga::model::manga::MangaStatus;
use crate::domain::schedule::release_activity::DAY_MS;
use crate::domain::schedule::release_history::ReleaseHistory;

const RECENT_RELEASES: usize = 10;
const MIN_RELEASES: usize = 3;
const STALL_FACTOR: i64 = 2;
const STALL_MIN_DAYS: i64 = 45;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
#[serde(tag = "type")]
pub enum ReleaseEstimate {
    Expected { at: i64, interval_days: i32 },
    Ended { reason: EndReason, last_upload: Option<i64> },
    Unknown { last_upload: Option<i64> },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, specta::Type)]
pub enum EndReason {
    Completed,
    Cancelled,
    Hiatus,
    Stalled,
}

crate::core::text_enum! {
    pub enum AniListStatus {
        Releasing = "Releasing",
        Finished = "Finished",
        Hiatus = "Hiatus",
        Cancelled = "Cancelled",
        NotYetReleased = "NotYetReleased",
    }
}

pub fn estimate_release(history: &ReleaseHistory, ani_list: Option<AniListStatus>, now: i64) -> ReleaseEstimate {
    let last_upload = history.latest_upload.or_else(|| history.upload_dates.iter().copied().max());
    if let Some(reason) = end_reason(history.manga.status, ani_list) {
        return ReleaseEstimate::Ended { reason, last_upload };
    }
    let mut release_days: Vec<i64> = history.upload_dates.iter().filter(|&&at| at > 0).map(|at| at / DAY_MS).collect();
    release_days.sort_unstable();
    release_days.dedup();
    let release_days = &release_days[release_days.len().saturating_sub(RECENT_RELEASES)..];
    let Some(last) = last_upload.filter(|_| release_days.len() >= MIN_RELEASES) else {
        return ReleaseEstimate::Unknown { last_upload };
    };
    let gaps: Vec<i64> = release_days.windows(2).map(|pair| pair[1] - pair[0]).collect();
    let Some(interval) = median(gaps).map(|gap| gap.max(1)) else {
        return ReleaseEstimate::Unknown { last_upload };
    };
    let silent_days = (now - last) / DAY_MS;
    if silent_days > (interval * STALL_FACTOR).max(STALL_MIN_DAYS) {
        return ReleaseEstimate::Ended { reason: EndReason::Stalled, last_upload };
    }
    ReleaseEstimate::Expected { at: last + interval * DAY_MS, interval_days: i32::try_from(interval).unwrap_or(i32::MAX) }
}

fn end_reason(status: MangaStatus, ani_list: Option<AniListStatus>) -> Option<EndReason> {
    match ani_list {
        Some(AniListStatus::Finished) => Some(EndReason::Completed),
        Some(AniListStatus::Cancelled) => Some(EndReason::Cancelled),
        Some(AniListStatus::Hiatus) => Some(EndReason::Hiatus),
        Some(AniListStatus::Releasing | AniListStatus::NotYetReleased) => None,
        None => match status {
            MangaStatus::Completed | MangaStatus::PublishingFinished => Some(EndReason::Completed),
            MangaStatus::Cancelled => Some(EndReason::Cancelled),
            MangaStatus::OnHiatus => Some(EndReason::Hiatus),
            MangaStatus::Unknown | MangaStatus::Ongoing | MangaStatus::Licensed => None,
        },
    }
}

fn median(mut values: Vec<i64>) -> Option<i64> {
    values.sort_unstable();
    let mid = values.len() / 2;
    match values.len() {
        0 => None,
        len if len % 2 == 1 => Some(values[mid]),
        _ => Some(i64::midpoint(values[mid - 1], values[mid])),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::manga::model::manga::{Manga, MangaMeta, UpdateStrategy};

    pub(crate) fn manga(status: MangaStatus) -> Manga {
        Manga {
            id: 1,
            source_id: "0".into(),
            url: String::new(),
            title: "Title".into(),
            thumbnail_url: None,
            thumbnail_url_last_fetched: 0,
            initialized: true,
            artist: None,
            author: None,
            description: None,
            genre: Vec::new(),
            status,
            in_library: true,
            source: None,
            update_strategy: UpdateStrategy::AlwaysUpdate,
            meta: MangaMeta::default(),
            real_url: None,
            last_fetched_at: None,
            chapters_last_fetched_at: None,
            in_library_at: 0,
            unread_count: None,
            download_count: None,
            chapter_count: None,
            last_chapter_read_time: None,
            age: None,
            chapters_age: None,
            bookmark_count: None,
            latest_upload_at: None,
            latest_fetch_at: None,
            last_read_at: None,
        }
    }

    fn history(status: MangaStatus, days: &[i64]) -> ReleaseHistory {
        let manga = manga(status);
        ReleaseHistory {
            manga,
            upload_dates: days.iter().map(|d| d * DAY_MS + 1000).collect(),
            latest_upload: None,
            ani_list_id: None,
            category_ids: vec![0],
        }
    }

    #[test]
    fn weekly_releases_are_expected_a_median_gap_after_the_last() {
        let h = history(MangaStatus::Ongoing, &[100, 107, 114, 121, 129]);
        let now = 130 * DAY_MS;
        assert_eq!(estimate_release(&h, None, now), ReleaseEstimate::Expected { at: 129 * DAY_MS + 1000 + 7 * DAY_MS, interval_days: 7 });
    }

    #[test]
    fn too_few_release_days_are_unknown() {
        let h = history(MangaStatus::Ongoing, &[100, 100, 107]);
        assert_eq!(estimate_release(&h, None, 108 * DAY_MS), ReleaseEstimate::Unknown { last_upload: Some(107 * DAY_MS + 1000) });
    }

    #[test]
    fn a_long_silence_is_stalled() {
        let h = history(MangaStatus::Ongoing, &[100, 101, 102, 103]);
        let estimate = estimate_release(&h, None, 103 * DAY_MS + 47 * DAY_MS);
        assert!(matches!(estimate_release(&h, None, 103 * DAY_MS + 45 * DAY_MS), ReleaseEstimate::Expected { .. }));
        assert!(matches!(estimate, ReleaseEstimate::Ended { reason: EndReason::Stalled, .. }));
    }

    #[test]
    fn ani_list_status_wins_over_the_source_status() {
        let h = history(MangaStatus::Completed, &[100, 107, 114]);
        assert!(matches!(estimate_release(&h, Some(AniListStatus::Releasing), 115 * DAY_MS), ReleaseEstimate::Expected { .. }));
        let h = history(MangaStatus::Ongoing, &[100, 107, 114]);
        assert!(matches!(estimate_release(&h, Some(AniListStatus::Hiatus), 115 * DAY_MS), ReleaseEstimate::Ended { reason: EndReason::Hiatus, .. }));
    }

    #[test]
    fn median_of_an_even_count_is_the_lower_mean() {
        assert_eq!(median(vec![3, 1, 4, 10]), Some(3));
        assert_eq!(median(vec![5]), Some(5));
        assert_eq!(median(vec![]), None);
        assert_eq!(median(vec![i64::MAX, i64::MAX]), Some(i64::MAX));
    }
}
