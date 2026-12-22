use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{
    delete_downloaded_chapter, delete_downloaded_chapters, DeleteDownloadedChapter, DeleteDownloadedChapters,
    fetch_chapter_pages, fetch_chapters, get_last_read_chapter, get_manga_chapters, get_mangas_chapters, get_read_history, update_chapter,
    update_chapter_meta, update_chapter_tracked, update_chapters, update_chapters_tracked, FetchChapterPages, FetchChapters,
    GetLastReadChapter, GetMangaChapters, GetMangasChapters, GetReadHistory, UpdateChapter, UpdateChapterMeta, UpdateChapterTracked,
    UpdateChapters, UpdateChaptersTracked,
};
use crate::data::scalars::long_string_scalar::{int, LongString};
use crate::data::manga::manga_repository_impl::ToManga;
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::chapter::model::chapter::{Chapter, ChapterMeta};
use crate::domain::chapter::model::read_history_page::ReadHistoryPage;
use crate::domain::chapter::service::chapter_repository::{ChapterPatch, ChapterRepository};
use crate::domain::updates::model::manga_and_chapter::MangaAndChapter;
use crate::domain::base::meta_key::MetaKey;

pub struct ChapterRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl ChapterRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

fn tracked_titles(records: impl IntoIterator<Item = (i64, i64)>) -> Vec<i64> {
    let mut titles: Vec<i64> = records.into_iter().filter(|(_, count)| *count > 0).map(|(manga_id, _)| manga_id).collect();
    titles.sort_unstable();
    titles.dedup();
    titles
}

impl ChapterRepository for ChapterRepositoryImpl {
    fn get_chapters(&self, manga_id: i64) -> Flow<'_, Vec<Chapter>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetMangaChapters>(get_manga_chapters::Variables { id: manga_id }).await?;
            Ok(data.chapters.nodes.into_iter().map(|c| c.to_chapter()).collect())
        })
    }

    fn get_chapters_of(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<Chapter>> {
        Box::pin(async move {
            if manga_ids.is_empty() {
                return Ok(Vec::new());
            }
            let data = self.apollo_client.query::<GetMangasChapters>(get_mangas_chapters::Variables { ids: manga_ids }).await?;
            Ok(data.chapters.nodes.into_iter().map(|c| c.to_chapter()).collect())
        })
    }

    fn get_last_read(&self) -> Flow<'_, Option<MangaAndChapter>> {
        Box::pin(async move {
            let chapters = self.apollo_client.query::<GetLastReadChapter>(get_last_read_chapter::Variables {}).await?.chapters;
            Ok(chapters
                .nodes
                .into_iter()
                .next()
                .map(|c| c.to_manga_and_chapter())
                .filter(|it| it.chapter.last_read_at.unwrap_or(0) > 0))
        })
    }

    fn get_read_history(&self, since: i64, first: i32, offset: i32) -> Flow<'_, ReadHistoryPage> {
        Box::pin(async move {
            let variables = get_read_history::Variables { since: LongString(since), first: first.into(), offset: offset.into() };
            let chapters = self.apollo_client.query::<GetReadHistory>(variables).await?.chapters;
            Ok(ReadHistoryPage {
                entries: chapters.nodes.into_iter().map(|c| c.to_manga_and_chapter()).collect(),
                has_next_page: chapters.page_info.has_next_page,
            })
        })
    }

    fn update_chapter(&self, chapter_id: i64, patch: ChapterPatch) -> Flow<'_, Vec<i64>> {
        Box::pin(async move {
            if patch.read == Some(true) {
                let patch = update_chapter_tracked::UpdateChapterPatchInput {
                    is_bookmarked: patch.bookmarked,
                    is_read: patch.read,
                    last_page_read: patch.last_page_read.map(i64::from),
                };
                let variables = update_chapter_tracked::Variables { id: chapter_id, patch };
                let chapter = self.apollo_client.mutation::<UpdateChapterTracked>(variables).await?.update_chapter.answered("save the chapter")?.chapter;
                return Ok(tracked_titles([(chapter.manga_id, chapter.manga.track_records.total_count)]));
            }
            let patch = update_chapter::UpdateChapterPatchInput {
                is_bookmarked: patch.bookmarked,
                is_read: patch.read,
                last_page_read: patch.last_page_read.map(i64::from),
            };
            self.apollo_client.mutation::<UpdateChapter>(update_chapter::Variables { id: chapter_id, patch }).await?;
            Ok(Vec::new())
        })
    }

    fn update_chapters(&self, chapter_ids: Vec<i64>, patch: ChapterPatch) -> Flow<'_, Vec<i64>> {
        Box::pin(async move {
            if patch.read == Some(true) {
                let patch = update_chapters_tracked::UpdateChapterPatchInput {
                    is_bookmarked: patch.bookmarked,
                    is_read: patch.read,
                    last_page_read: patch.last_page_read.map(i64::from),
                };
                let variables = update_chapters_tracked::Variables { id: chapter_ids, patch };
                let chapters = self.apollo_client.mutation::<UpdateChaptersTracked>(variables).await?.update_chapters.answered("save the chapters")?.chapters;
                return Ok(tracked_titles(chapters.into_iter().map(|chapter| (chapter.manga_id, chapter.manga.track_records.total_count))));
            }
            let patch = update_chapters::UpdateChapterPatchInput {
                is_bookmarked: patch.bookmarked,
                is_read: patch.read,
                last_page_read: patch.last_page_read.map(i64::from),
            };
            self.apollo_client.mutation::<UpdateChapters>(update_chapters::Variables { id: chapter_ids, patch }).await?;
            Ok(Vec::new())
        })
    }

    fn update_chapter_meta(&self, chapter_id: i64, key: MetaKey, value: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client
                .mutation::<UpdateChapterMeta>(update_chapter_meta::Variables { id: chapter_id, key: key.as_str().to_owned(), value })
                .await?;
            Ok(())
        })
    }

    fn delete_downloaded_chapter(&self, chapter_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client
                .mutation::<DeleteDownloadedChapter>(delete_downloaded_chapter::Variables { id: chapter_id })
                .await?;
            Ok(())
        })
    }

    fn delete_downloaded_chapters(&self, chapter_ids: Vec<i64>) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client
                .mutation::<DeleteDownloadedChapters>(delete_downloaded_chapters::Variables { ids: chapter_ids })
                .await?;
            Ok(())
        })
    }

    fn fetch_chapters(&self, manga_id: i64) -> Flow<'_, Vec<Chapter>> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<FetchChapters>(fetch_chapters::Variables { manga_id }).await?;
            let fetched = data.fetch_chapters.answered("fetch the chapters")?;
            Ok(fetched.chapters.into_iter().map(|c| c.to_chapter()).collect())
        })
    }

    fn get_pages(&self, chapter_id: i64) -> Flow<'_, Vec<String>> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<FetchChapterPages>(fetch_chapter_pages::Variables { id: chapter_id }).await?;
            let pages = data.fetch_chapter_pages.answered("list the pages")?;
            Ok(pages.pages)
        })
    }
}

trait ToChapter {
    fn to_chapter(self) -> Chapter;
}

macro_rules! chapter_fragment {
    ($($module:ident),+) => {$(
        impl ToChapter for $module::ChapterFragment {
            fn to_chapter(self) -> Chapter {
                let meta = |key: &str| self.meta.iter().find(|m| m.key == key).map(|m| m.value.trim().to_owned());
                let meta = ChapterMeta {
                    bunko_page_offset: meta(MetaKey::PageOffset.as_str()).and_then(|v| v.parse().ok()).unwrap_or(0),
                    history_hidden_at: meta(MetaKey::HistoryHiddenAt.as_str()).and_then(|v| v.parse().ok()).unwrap_or(0),
                };
                Chapter {
                    id: self.id,
                    url: self.url,
                    name: self.name,
                    upload_date: self.upload_date.0,
                    chapter_number: self.chapter_number as f32,
                    scanlator: self.scanlator,
                    manga_id: self.manga_id,
                    read: self.is_read,
                    bookmarked: self.is_bookmarked,
                    last_page_read: int(self.last_page_read),
                    index: int(self.source_order),
                    fetched_at: self.fetched_at.0,
                    real_url: self.real_url,
                    page_count: Some(int(self.page_count)),
                    last_read_at: Some(self.last_read_at.0),
                    downloaded: self.is_downloaded,
                    meta,
                }
            }
        }
    )+};
}

chapter_fragment!(get_manga_chapters, get_mangas_chapters, fetch_chapters, get_read_history, get_last_read_chapter);

trait ToMangaAndChapter {
    fn to_manga_and_chapter(self) -> MangaAndChapter;
}

macro_rules! chapter_with_manga_fragment {
    ($($module:ident),+) => {$(
        impl ToMangaAndChapter for $module::ChapterWithMangaFragment {
            fn to_manga_and_chapter(self) -> MangaAndChapter {
                MangaAndChapter { manga: self.manga.to_manga(None), chapter: self.chapter_fragment.to_chapter() }
            }
        }
    )+};
}

chapter_with_manga_fragment!(get_read_history, get_last_read_chapter);

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_read_asks_a_track_sync_only_for_titles_with_track_records() {
        let answer = r#"{"updateChapters":{"chapters":[
            {"mangaId":7,"manga":{"trackRecords":{"totalCount":0}}},
            {"mangaId":3,"manga":{"trackRecords":{"totalCount":2}}},
            {"mangaId":3,"manga":{"trackRecords":{"totalCount":2}}},
            {"mangaId":5,"manga":{"trackRecords":{"totalCount":0}}}
        ]}}"#;
        let data: update_chapters_tracked::ResponseData = serde_json::from_str(answer).unwrap();
        let chapters = data.update_chapters.unwrap().chapters;
        assert_eq!(tracked_titles(chapters.into_iter().map(|c| (c.manga_id, c.manga.track_records.total_count))), [3]);
        let untracked = r#"{"updateChapter":{"chapter":{"mangaId":7,"manga":{"trackRecords":{"totalCount":0}}}}}"#;
        let chapter = serde_json::from_str::<update_chapter_tracked::ResponseData>(untracked).unwrap().update_chapter.unwrap().chapter;
        assert!(tracked_titles([(chapter.manga_id, chapter.manga.track_records.total_count)]).is_empty());
    }
}
