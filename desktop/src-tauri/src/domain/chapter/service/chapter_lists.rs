use std::collections::VecDeque;
use std::sync::{Arc, Mutex, PoisonError};

use crate::domain::chapter::model::chapter::Chapter;

const KEPT: usize = 4;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ListOwner {
    MangaScreen,
    Reader,
}

struct Kept {
    owner: ListOwner,
    manga_id: i64,
    chapters: Arc<[Chapter]>,
}

#[derive(Default)]
pub struct ChapterLists {
    lists: Mutex<VecDeque<Kept>>,
}

impl ChapterLists {
    pub fn keep(&self, owner: ListOwner, manga_id: i64, chapters: &[Chapter]) {
        let mut lists = self.lists.lock().unwrap_or_else(PoisonError::into_inner);
        lists.retain(|kept| (kept.owner, kept.manga_id) != (owner, manga_id));
        lists.push_front(Kept { owner, manga_id, chapters: Arc::from(chapters) });
        if lists.iter().filter(|kept| kept.owner == owner).count() > KEPT {
            if let Some(oldest) = lists.iter().rposition(|kept| kept.owner == owner) {
                lists.remove(oldest);
            }
        }
    }

    pub fn get(&self, owner: ListOwner, manga_id: i64) -> Option<Arc<[Chapter]>> {
        let lists = self.lists.lock().unwrap_or_else(PoisonError::into_inner);
        lists.iter().find(|kept| (kept.owner, kept.manga_id) == (owner, manga_id)).map(|kept| Arc::clone(&kept.chapters))
    }

    pub fn patch(&self, chapter_ids: &[i64], change: impl Fn(&mut Chapter)) {
        let mut lists = self.lists.lock().unwrap_or_else(PoisonError::into_inner);
        for kept in lists.iter_mut() {
            if !kept.chapters.iter().any(|c| chapter_ids.contains(&c.id)) {
                continue;
            }
            let mut patched = kept.chapters.to_vec();
            patched.iter_mut().filter(|c| chapter_ids.contains(&c.id)).for_each(&change);
            kept.chapters = Arc::from(patched);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::chapter::model::chapter::ChapterMeta;

    fn chapter(id: i64, manga_id: i64) -> Chapter {
        Chapter {
            id,
            url: String::new(),
            name: format!("Chapter {id}"),
            upload_date: 0,
            chapter_number: id as f32,
            scanlator: None,
            manga_id,
            read: false,
            bookmarked: false,
            last_page_read: 0,
            index: id as i32,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: false,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn keeps_the_latest_lists_per_owner_and_patches_every_copy() {
        let lists = ChapterLists::default();
        lists.keep(ListOwner::MangaScreen, 1, &[chapter(10, 1), chapter(11, 1)]);
        lists.keep(ListOwner::Reader, 1, &[chapter(10, 1)]);
        lists.patch(&[10], |c| c.read = true);
        assert!(lists.get(ListOwner::MangaScreen, 1).unwrap()[0].read);
        assert!(!lists.get(ListOwner::MangaScreen, 1).unwrap()[1].read);
        assert!(lists.get(ListOwner::Reader, 1).unwrap()[0].read);
        for manga_id in 2..=KEPT as i64 + 1 {
            lists.keep(ListOwner::MangaScreen, manga_id, &[chapter(manga_id * 10, manga_id)]);
        }
        assert!(lists.get(ListOwner::MangaScreen, 1).is_none());
        assert!(lists.get(ListOwner::MangaScreen, KEPT as i64 + 1).is_some());
        assert!(lists.get(ListOwner::Reader, 1).is_some());
    }
}
