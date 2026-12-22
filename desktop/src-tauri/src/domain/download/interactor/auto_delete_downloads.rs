use std::collections::{BTreeMap, HashSet};
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;

use tokio::sync::mpsc;

use crate::core::blocking::blocking_result;
use crate::core::line_file::{LineCodec, LineFile};
use crate::core::once::StartOnce;
use crate::domain::category::interactor::get_manga_categories::GetMangaCategories;
use crate::domain::chapter::interactor::delete_chapter_download::DeleteChapterDownload;
use crate::domain::chapter::interactor::get_chapters::GetChapters;
use crate::domain::chapter::interactor::get_mangas_chapters::GetMangasChapters;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::model::chapter_list_filter::without_excluded_scanlators;
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::download::service::download_preferences::DownloadPreferences;
use crate::domain::manga::interactor::get_manga::GetManga;
use crate::domain::manga::model::manga::Manga;
use crate::domain::source::model::source::LOCAL_SOURCE_ID;
use crate::error::AppResult;
use crate::domain::category::model::category::Category;

const LOOKUP_TIMEOUT: Duration = Duration::from_secs(5);

enum Request {
    ReaderAt(Option<i64>),
    ReaderRead { manga_id: i64, chapter_id: i64 },
    MarkedRead { manga_id: i64, chapters: Vec<Candidate> },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Candidate {
    id: i64,
    bookmarked: bool,
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct MarkedChapters {
    by_manga: BTreeMap<i64, Vec<Candidate>>,
}

impl MarkedChapters {
    fn of(chapters: &[Chapter], ids: &HashSet<i64>) -> Self {
        let mut by_manga: BTreeMap<i64, Vec<Candidate>> = BTreeMap::new();
        for chapter in chapters.iter().filter(|it| ids.contains(&it.id) && !it.read && it.downloaded) {
            by_manga.entry(chapter.manga_id).or_default().push(Candidate { id: chapter.id, bookmarked: chapter.bookmarked });
        }
        Self { by_manga }
    }
}

#[derive(Default)]
struct ReaderHold {
    reader_chapter: Option<i64>,
    held_until_reader_leaves: BTreeMap<i64, i64>,
}

pub struct AutoDeleteDownloads {
    download_preferences: Arc<DownloadPreferences>,
    get_manga: Arc<GetManga>,
    get_chapters: Arc<GetChapters>,
    get_mangas_chapters: Arc<GetMangasChapters>,
    get_manga_categories: Arc<GetMangaCategories>,
    delete_chapter_download: Arc<DeleteChapterDownload>,
    held_file: Arc<LineFile<HeldLines>>,
    requests: mpsc::UnboundedSender<Request>,
    receiver: StartOnce<mpsc::UnboundedReceiver<Request>>,
}

impl AutoDeleteDownloads {
    pub fn new(
        download_preferences: Arc<DownloadPreferences>,
        get_manga: Arc<GetManga>,
        get_chapters: Arc<GetChapters>,
        get_mangas_chapters: Arc<GetMangasChapters>,
        get_manga_categories: Arc<GetMangaCategories>,
        delete_chapter_download: Arc<DeleteChapterDownload>,
        held_file: PathBuf,
    ) -> Self {
        let (requests, receiver) = mpsc::unbounded_channel();
        Self {
            download_preferences,
            get_manga,
            get_chapters,
            get_mangas_chapters,
            get_manga_categories,
            delete_chapter_download,
            held_file: Arc::new(LineFile::new(held_file)),
            requests,
            receiver: StartOnce::new(receiver),
        }
    }

    pub fn start(self: &Arc<Self>) {
        let Some(mut requests) = self.receiver.claim() else {
            return;
        };
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            let file = Arc::clone(&this.held_file);
            let held_until_reader_leaves = blocking_result(move || file.load()).await.unwrap_or_else(|err| {
                tracing::warn!("The chapters held for deletion are unreadable: {err}");
                BTreeMap::new()
            });
            let mut hold = ReaderHold { reader_chapter: None, held_until_reader_leaves };
            if !hold.held_until_reader_leaves.is_empty() {
                if let Err(err) = this.handle(&mut hold, Request::ReaderAt(None)).await {
                    tracing::warn!("Automatic download deletion failed: {err}");
                }
            }
            while let Some(request) = requests.recv().await {
                if let Err(err) = this.handle(&mut hold, request).await {
                    tracing::warn!("Automatic download deletion failed: {err}");
                }
            }
        });
    }

    pub fn on_reader_read(&self, manga_id: i64, chapter_id: i64) {
        if manga_id < 0 || self.download_preferences.delete_after_reading() == 0 {
            return;
        }
        let _ = self.requests.send(Request::ReaderRead { manga_id, chapter_id });
    }

    pub async fn unread_before_marking(&self, manga_ids: &[i64], chapter_ids: &[i64]) -> MarkedChapters {
        if chapter_ids.is_empty() || !self.download_preferences.delete_after_marked_read() {
            return MarkedChapters::default();
        }
        let ids: HashSet<i64> = chapter_ids.iter().copied().collect();
        let manga_ids = distinct(manga_ids);
        match tokio::time::timeout(LOOKUP_TIMEOUT, self.get_mangas_chapters.r#await(&manga_ids)).await {
            Ok(Ok(chapters)) => MarkedChapters::of(&chapters, &ids),
            Ok(Err(_)) => MarkedChapters::default(),
            Err(_) => {
                tracing::warn!("Chapter lookup before marking read timed out, nothing will be auto-deleted");
                MarkedChapters::default()
            }
        }
    }

    pub fn on_marked_read(&self, marked: MarkedChapters) {
        if !self.download_preferences.delete_after_marked_read() {
            return;
        }
        for (manga_id, chapters) in marked.by_manga {
            let _ = self.requests.send(Request::MarkedRead { manga_id, chapters });
        }
    }

    pub fn set_reader_chapter(&self, chapter_id: i64) {
        let _ = self.requests.send(Request::ReaderAt(Some(chapter_id)));
    }

    pub fn reader_closed(&self) {
        let _ = self.requests.send(Request::ReaderAt(None));
    }

    async fn handle(&self, hold: &mut ReaderHold, request: Request) -> AppResult<()> {
        match request {
            Request::ReaderAt(chapter_id) => {
                hold.reader_chapter = chapter_id;
                self.release_chapters_reader_left(hold).await
            }
            Request::ReaderRead { manga_id, chapter_id } => {
                let slot = self.download_preferences.delete_after_reading();
                if slot == 0 {
                    return Ok(());
                }
                self.delete_picked(hold, manga_id, |chapters, options| nth_to_last_read(chapters, chapter_id, slot, options).into_iter().collect())
                    .await
            }
            Request::MarkedRead { manga_id, chapters } => {
                if !self.download_preferences.delete_after_marked_read() || self.eligible(manga_id).await?.is_none() {
                    return Ok(());
                }
                self.delete(hold, manga_id, chapters).await
            }
        }
    }

    async fn release_chapters_reader_left(&self, hold: &mut ReaderHold) -> AppResult<()> {
        let reader_chapter = hold.reader_chapter;
        let released: Vec<(i64, i64)> =
            hold.held_until_reader_leaves.iter().filter(|(id, _)| Some(**id) != reader_chapter).map(|(id, manga)| (*id, *manga)).collect();
        if released.is_empty() {
            return Ok(());
        }
        for (chapter_id, _) in &released {
            hold.held_until_reader_leaves.remove(chapter_id);
        }
        self.save_held(&hold.held_until_reader_leaves).await;
        if self.download_preferences.delete_after_reading() == 0 && !self.download_preferences.delete_after_marked_read() {
            return Ok(());
        }
        let mut by_manga: BTreeMap<i64, HashSet<i64>> = BTreeMap::new();
        for (chapter_id, manga_id) in released {
            by_manga.entry(manga_id).or_default().insert(chapter_id);
        }
        let mut result = Ok(());
        let mut kept = false;
        for (manga_id, ids) in by_manga {
            let chapters: Vec<i64> = ids.iter().copied().collect();
            if let Err(err) = self.delete_picked(hold, manga_id, |_, _| ids).await {
                if err.is_network() {
                    hold.held_until_reader_leaves.extend(chapters.into_iter().map(|chapter_id| (chapter_id, manga_id)));
                    kept = true;
                }
                result = Err(err);
            }
        }
        if kept {
            self.save_held(&hold.held_until_reader_leaves).await;
        }
        result
    }

    async fn eligible(&self, manga_id: i64) -> AppResult<Option<Manga>> {
        let manga = self.get_manga.as_flow(manga_id).await?;
        if manga.source_id == LOCAL_SOURCE_ID || self.is_excluded(manga_id).await? {
            return Ok(None);
        }
        Ok(Some(manga))
    }

    async fn delete_picked(
        &self,
        hold: &mut ReaderHold,
        manga_id: i64,
        select: impl FnOnce(&[Chapter], Option<&ChapterListOptions>) -> HashSet<i64>,
    ) -> AppResult<()> {
        let Some(manga) = self.eligible(manga_id).await? else {
            return Ok(());
        };
        let chapters = self.get_chapters.as_flow(manga_id).await?;
        let selected = select(&chapters, manga.meta.chapter_options.as_ref());
        let candidates = chapters
            .iter()
            .filter(|it| selected.contains(&it.id) && it.read && it.downloaded)
            .map(|it| Candidate { id: it.id, bookmarked: it.bookmarked })
            .collect();
        self.delete(hold, manga_id, candidates).await
    }

    async fn delete(&self, hold: &mut ReaderHold, manga_id: i64, candidates: Vec<Candidate>) -> AppResult<()> {
        let allow_bookmarked = self.download_preferences.delete_bookmarked();
        let (held, now): (Vec<Candidate>, Vec<Candidate>) = candidates
            .into_iter()
            .filter(|it| allow_bookmarked || !it.bookmarked)
            .partition(|it| Some(it.id) == hold.reader_chapter);
        if !held.is_empty() {
            hold.held_until_reader_leaves.extend(held.iter().map(|it| (it.id, manga_id)));
            self.save_held(&hold.held_until_reader_leaves).await;
        }
        if now.is_empty() {
            return Ok(());
        }
        let ids: Vec<i64> = now.iter().map(|it| it.id).collect();
        tracing::info!("Deleting read downloads {ids:?} of manga {manga_id}");
        self.delete_chapter_download.as_flow(&ids, &[manga_id]).await
    }

    async fn save_held(&self, held: &BTreeMap<i64, i64>) {
        let (file, held) = (Arc::clone(&self.held_file), held.clone());
        if let Err(err) = blocking_result(move || file.save(&held)).await {
            tracing::warn!("Could not save the chapters held for deletion: {err}");
        }
    }

    async fn is_excluded(&self, manga_id: i64) -> AppResult<bool> {
        let excluded = self.download_preferences.delete_excluded_categories();
        if excluded.is_empty() {
            return Ok(false);
        }
        let categories = self.get_manga_categories.as_flow(manga_id).await?;
        if categories.is_empty() {
            return Ok(excluded.contains(&Category::DEFAULT_ID));
        }
        Ok(categories.iter().any(|it| excluded.contains(&it.id)))
    }
}

fn distinct(manga_ids: &[i64]) -> Vec<i64> {
    let mut ids: Vec<i64> = manga_ids.iter().copied().filter(|it| *it >= 0).collect();
    ids.sort_unstable();
    ids.dedup();
    ids
}

struct HeldLines;

impl LineCodec for HeldLines {
    type Entry = (i64, i64);
    type Ref<'a> = (&'a i64, &'a i64);

    fn encode((chapter, manga): Self::Ref<'_>) -> String {
        format!("{chapter} {manga}")
    }

    fn decode(line: &str) -> Option<Self::Entry> {
        let (chapter, manga) = line.split_once(' ')?;
        Some((chapter.parse().ok()?, manga.parse().ok()?))
    }
}

fn nth_to_last_read(chapters: &[Chapter], finished: i64, slot: u32, options: Option<&ChapterListOptions>) -> Option<i64> {
    if slot == 0 {
        return None;
    }
    let visible: Option<HashSet<i64>> = options.map(|options| without_excluded_scanlators(chapters, options).iter().map(|it| it.id).collect());
    let mut order: Vec<&Chapter> =
        chapters.iter().filter(|it| it.id == finished || visible.as_ref().is_none_or(|visible| visible.contains(&it.id))).collect();
    order.sort_by_key(|it| it.index);
    let position = order.iter().position(|it| it.id == finished)?;
    let target = position.checked_sub(slot as usize - 1)?;
    order.get(target).map(|it| it.id)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::files::TestDir;
    use crate::domain::chapter::model::chapter::ChapterMeta;

    fn chapter(index: i32, scanlator: Option<&str>) -> Chapter {
        Chapter {
            id: i64::from(index) * 10,
            url: String::new(),
            name: format!("Chapter {index}"),
            upload_date: 0,
            chapter_number: index as f32,
            scanlator: scanlator.map(str::to_owned),
            manga_id: 1,
            read: true,
            bookmarked: false,
            last_page_read: 0,
            index,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: true,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn nth_to_last_read_counts_back_in_reading_order() {
        let chapters: Vec<Chapter> = [3, 1, 4, 2].into_iter().map(|i| chapter(i, None)).collect();
        assert_eq!(nth_to_last_read(&chapters, 40, 1, None), Some(40));
        assert_eq!(nth_to_last_read(&chapters, 40, 2, None), Some(30));
        assert_eq!(nth_to_last_read(&chapters, 40, 4, None), Some(10));
        assert_eq!(nth_to_last_read(&chapters, 40, 5, None), None);
        assert_eq!(nth_to_last_read(&chapters, 40, 0, None), None);
        assert_eq!(nth_to_last_read(&chapters, 99, 1, None), None);
    }

    #[test]
    fn nth_to_last_read_skips_excluded_scanlators_but_not_the_finished_chapter() {
        let chapters = vec![chapter(1, Some("A")), chapter(2, Some("B")), chapter(3, Some("A")), chapter(4, Some("B"))];
        let mut options = ChapterListOptions::default();
        options.excluded_scanlators.insert("B".to_owned());
        assert_eq!(nth_to_last_read(&chapters, 30, 2, Some(&options)), Some(10));
        assert_eq!(nth_to_last_read(&chapters, 40, 2, Some(&options)), Some(30));
    }

    #[test]
    fn marked_chapters_are_the_unread_downloaded_ones_by_title() {
        let mut chapters: Vec<Chapter> = (1..=4).map(|i| chapter(i, None)).collect();
        chapters[0].read = false;
        chapters[1].read = false;
        chapters[1].bookmarked = true;
        chapters[1].manga_id = 2;
        chapters[2].read = false;
        chapters[2].downloaded = false;
        let marked = MarkedChapters::of(&chapters, &HashSet::from([10, 20, 30, 40]));
        assert_eq!(
            marked.by_manga,
            BTreeMap::from([(1, vec![Candidate { id: 10, bookmarked: false }]), (2, vec![Candidate { id: 20, bookmarked: true }])])
        );
        assert_eq!(MarkedChapters::of(&chapters, &HashSet::from([30, 40])), MarkedChapters::default());
    }

    #[test]
    fn held_chapters_survive_a_restart() {
        let dir = TestDir::new("auto-delete-held");
        let file = LineFile::<HeldLines>::new(dir.join("held"));
        assert!(file.load::<BTreeMap<i64, i64>>().unwrap().is_empty());
        file.save(&BTreeMap::from([(5, 1), (7, 2)])).unwrap();
        assert_eq!(std::fs::read_to_string(file.path()).unwrap(), "5 1\n7 2");
        assert_eq!(file.load::<BTreeMap<i64, i64>>().unwrap(), BTreeMap::from([(5, 1), (7, 2)]));
        file.save(&BTreeMap::new()).unwrap();
        assert!(!file.path().exists());
    }
}
