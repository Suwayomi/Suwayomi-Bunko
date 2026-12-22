use std::sync::Arc;

use crate::core::flow::logged;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::model::read_history_page::ReadHistoryPage;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::global::service::global_repository::GlobalRepository;
use crate::domain::server_listeners::ServerListeners;
use crate::error::AppResult;
use crate::domain::base::meta_key::MetaKey;

pub struct ReadHistory {
    chapter_repository: Arc<dyn ChapterRepository>,
    global_repository: Arc<dyn GlobalRepository>,
    server_listeners: Arc<ServerListeners>,
}

impl ReadHistory {
    pub const PAGE_SIZE: i32 = 50;

    pub fn new(
        chapter_repository: Arc<dyn ChapterRepository>,
        global_repository: Arc<dyn GlobalRepository>,
        server_listeners: Arc<ServerListeners>,
    ) -> Self {
        Self { chapter_repository, global_repository, server_listeners }
    }

    pub async fn cleared_at(&self) -> AppResult<i64> {
        let meta = logged(self.global_repository.get_global_meta(), || "Failed to get the history's clear date".to_owned()).await?;
        Ok(meta.history_cleared_at)
    }

    pub async fn page(&self, cleared_at: i64, offset: i32, count: i32) -> AppResult<ReadHistoryPage> {
        let page = self.chapter_repository.get_read_history(cleared_at, count, offset);
        let mut page = logged(page, || format!("Failed to get read history from {offset}")).await?;
        page.entries.retain(|entry| is_visible_in_history(&entry.chapter));
        Ok(page)
    }

    pub async fn remove(&self, chapter_id: i64, manga_id: i64, last_read_at: Option<i64>) -> AppResult<()> {
        let Some(read_at) = last_read_at else { return Ok(()) };
        let hide = self.chapter_repository.update_chapter_meta(chapter_id, MetaKey::HistoryHiddenAt, read_at.to_string());
        logged(hide, || format!("Failed to remove chapter {chapter_id} from history")).await?;
        self.server_listeners.update_manga([manga_id]);
        Ok(())
    }

    pub async fn clear(&self, newest_read_at: i64) -> AppResult<()> {
        let clear = self.global_repository.update_global_meta(MetaKey::HistoryClearedAt, newest_read_at.to_string());
        logged(clear, || "Failed to clear the history".to_owned()).await
    }
}

fn is_visible_in_history(chapter: &Chapter) -> bool {
    chapter.last_read_at.unwrap_or(0) > chapter.meta.history_hidden_at
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::chapter::model::chapter::ChapterMeta;

    fn read_at(last_read_at: Option<i64>, history_hidden_at: i64) -> Chapter {
        Chapter {
            id: 1,
            url: String::new(),
            name: String::new(),
            upload_date: 0,
            chapter_number: 1.0,
            scanlator: None,
            manga_id: 1,
            read: false,
            bookmarked: false,
            last_page_read: 0,
            index: 0,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at,
            downloaded: false,
            meta: ChapterMeta { bunko_page_offset: 0, history_hidden_at },
        }
    }

    #[test]
    fn a_removed_entry_returns_when_the_chapter_is_read_again() {
        assert!(is_visible_in_history(&read_at(Some(100), 0)));
        assert!(!is_visible_in_history(&read_at(Some(100), 100)));
        assert!(is_visible_in_history(&read_at(Some(101), 100)));
        assert!(!is_visible_in_history(&read_at(None, 0)));
        assert!(!is_visible_in_history(&read_at(Some(0), 0)));
    }
}
