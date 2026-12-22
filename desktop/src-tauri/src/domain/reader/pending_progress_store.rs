use std::collections::BTreeMap;
use std::path::PathBuf;
use std::sync::{Mutex, PoisonError};

use super::chapter_progress::ChapterProgress;
use crate::core::line_file::{LineCodec, LineFile};
use crate::error::AppResult;

pub type PendingQueue = BTreeMap<i64, ChapterProgress>;

struct ProgressLines;

impl LineCodec for ProgressLines {
    type Entry = (i64, ChapterProgress);
    type Ref<'a> = (&'a i64, &'a ChapterProgress);

    fn encode((_, progress): Self::Ref<'_>) -> String {
        progress.encode()
    }

    fn decode(line: &str) -> Option<Self::Entry> {
        ChapterProgress::decode(line).map(|progress| (progress.chapter_id, progress))
    }
}

pub struct PendingProgressStore {
    file: LineFile<ProgressLines>,
    on_disk: Mutex<Option<PendingQueue>>,
}

impl PendingProgressStore {
    pub fn new(file: PathBuf) -> Self {
        Self { file: LineFile::owner_only(file), on_disk: Mutex::new(None) }
    }

    pub fn load(&self) -> PendingQueue {
        let queue: PendingQueue = self.file.load_or_empty();
        *self.on_disk.lock().unwrap_or_else(PoisonError::into_inner) = Some(queue.clone());
        queue
    }

    pub fn save(&self, current: impl FnOnce() -> PendingQueue) -> AppResult<bool> {
        let mut on_disk = self.on_disk.lock().unwrap_or_else(PoisonError::into_inner);
        let Some(on_disk) = on_disk.as_mut() else {
            return Ok(false);
        };
        let current = current();
        if *on_disk == current {
            return Ok(false);
        }
        self.file.save(&current)?;
        *on_disk = current;
        Ok(true)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::files::TestDir;

    fn queue(entries: &[(i64, i32)]) -> PendingQueue {
        entries
            .iter()
            .map(|&(id, page)| (id, ChapterProgress { last_page_read: Some(page), ..ChapterProgress::new(id, 1) }))
            .collect()
    }

    #[test]
    fn only_a_changed_queue_is_written_and_nothing_before_the_load() {
        let dir = TestDir::new("pending-progress");
        let path = dir.join("pending_progress");
        std::fs::write(&path, "5\t1\t\t2\t").unwrap();
        let store = PendingProgressStore::new(path.clone());
        assert!(!store.save(|| queue(&[])).unwrap());
        assert!(path.exists());
        assert_eq!(store.load(), queue(&[(5, 2)]));
        assert!(!store.save(|| queue(&[(5, 2)])).unwrap());
        assert!(store.save(|| queue(&[(5, 2), (6, 3)])).unwrap());
        assert!(!store.save(|| queue(&[(5, 2), (6, 3)])).unwrap());
        assert_eq!(PendingProgressStore::new(path.clone()).load(), queue(&[(5, 2), (6, 3)]));
        assert!(store.save(|| queue(&[])).unwrap());
        assert!(!path.exists());
    }
}
