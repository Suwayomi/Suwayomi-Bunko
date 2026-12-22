use std::collections::BTreeMap;

use crate::core::line_file::{LineCodec, LineFile};
use crate::domain::schedule::release_estimate::AniListStatus;
use crate::error::AppResult;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct StoredStatus {
    pub status: Option<AniListStatus>,
    pub fetched_at: i64,
}

pub trait AniListStatusStore: Send + Sync {
    fn load(&self) -> BTreeMap<i64, StoredStatus>;

    fn save(&self, entries: &BTreeMap<i64, StoredStatus>) -> AppResult<()>;
}

pub struct StatusLines;

impl LineCodec for StatusLines {
    type Entry = (i64, StoredStatus);
    type Ref<'a> = (&'a i64, &'a StoredStatus);

    fn encode((id, entry): Self::Ref<'_>) -> String {
        format!("{id} {} {}", entry.status.map_or("-", AniListStatus::as_str), entry.fetched_at)
    }

    fn decode(line: &str) -> Option<Self::Entry> {
        let parts: Vec<&str> = line.split(' ').collect();
        let [id, status, fetched_at] = parts[..] else { return None };
        let status = match status {
            "-" => None,
            name => Some(AniListStatus::parse(name)?),
        };
        Some((id.parse().ok()?, StoredStatus { status, fetched_at: fetched_at.parse().ok()? }))
    }
}

pub type AniListStatusFile = LineFile<StatusLines>;

impl AniListStatusStore for AniListStatusFile {
    fn load(&self) -> BTreeMap<i64, StoredStatus> {
        self.load_or_empty()
    }

    fn save(&self, entries: &BTreeMap<i64, StoredStatus>) -> AppResult<()> {
        LineFile::save(self, entries)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::files::TestDir;

    #[test]
    fn statuses_round_trip_in_the_android_format() {
        let dir = TestDir::new("ani-list-statuses");
        let file = AniListStatusFile::new(dir.join("ani_list_statuses"));
        let mut entries = BTreeMap::new();
        entries.insert(30013, StoredStatus { status: Some(AniListStatus::NotYetReleased), fetched_at: 5 });
        entries.insert(7, StoredStatus { status: None, fetched_at: 9 });
        AniListStatusStore::save(&file, &entries).unwrap();
        assert_eq!(std::fs::read_to_string(file.path()).unwrap(), "7 - 9\n30013 NotYetReleased 5");
        assert_eq!(AniListStatusStore::load(&file), entries);
        let broken: BTreeMap<i64, StoredStatus> =
            "1 Bogus 2\nnot a line\n3 Hiatus x".lines().filter_map(StatusLines::decode).collect();
        assert!(broken.is_empty());
    }
}
