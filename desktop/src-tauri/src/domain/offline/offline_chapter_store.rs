use std::fs;
use std::path::{Path, PathBuf};

use crate::core::files::{read_optional, write_atomic, write_disposable_in_place, SCRATCH_SUFFIX};
use crate::domain::chapter::model::chapter::{Chapter, ChapterMeta};
use crate::error::AppResult;

const META: &str = "chapter.meta";
const PAGE_EXT: &str = ".page";
const COVER: &str = "cover";
const FIELDS: usize = 13;

pub struct OfflineChapterStore {
    root: PathBuf,
}

impl OfflineChapterStore {
    pub fn new(root: PathBuf) -> Self {
        Self { root }
    }

    fn manga_dir(&self, manga_id: i64) -> PathBuf {
        self.root.join(manga_id.to_string())
    }

    fn chapter_dir(&self, manga_id: i64, chapter_id: i64) -> PathBuf {
        self.manga_dir(manga_id).join(chapter_id.to_string())
    }

    fn meta_path(&self, manga_id: i64, chapter_id: i64) -> PathBuf {
        self.chapter_dir(manga_id, chapter_id).join(META)
    }

    pub fn is_downloaded(&self, manga_id: i64, chapter_id: i64) -> bool {
        self.meta_path(manga_id, chapter_id).is_file()
    }

    pub fn read_meta(&self, manga_id: i64, chapter_id: i64) -> Option<OfflineChapterMeta> {
        let path = self.meta_path(manga_id, chapter_id);
        match read_optional(&path) {
            Ok(text) => OfflineChapterMeta::decode(&text?),
            Err(err) => {
                tracing::warn!("{} unreadable: {err}", path.display());
                None
            }
        }
    }

    pub fn page_path(&self, manga_id: i64, chapter_id: i64, index: i32) -> Option<PathBuf> {
        Some(self.chapter_dir(manga_id, chapter_id).join(format!("{index}{PAGE_EXT}"))).filter(|p| p.is_file())
    }

    pub fn has_page(&self, manga_id: i64, chapter_id: i64, index: i32) -> bool {
        self.page_path(manga_id, chapter_id, index).is_some()
    }

    pub fn chapters_of(&self, manga_id: i64) -> Vec<Chapter> {
        numbered(&self.manga_dir(manga_id))
            .into_iter()
            .filter_map(|chapter_id| self.read_meta(manga_id, chapter_id))
            .map(|meta| meta.chapter)
            .collect()
    }

    pub fn all(&self) -> Vec<OfflineChapterMeta> {
        numbered(&self.root)
            .into_iter()
            .flat_map(|manga_id| {
                numbered(&self.manga_dir(manga_id)).into_iter().filter_map(move |chapter_id| self.read_meta(manga_id, chapter_id))
            })
            .collect()
    }

    pub fn size_bytes(&self) -> u64 {
        fn walk(dir: &Path) -> u64 {
            fs::read_dir(dir)
                .into_iter()
                .flatten()
                .flatten()
                .map(|entry| match entry.file_type() {
                    Ok(kind) if kind.is_dir() => walk(&entry.path()),
                    _ => entry.metadata().map_or(0, |m| m.len()),
                })
                .sum()
        }
        walk(&self.root)
    }

    pub fn write_page(&self, manga_id: i64, chapter_id: i64, index: i32, bytes: &[u8]) -> AppResult<()> {
        write_disposable_in_place(&self.chapter_dir(manga_id, chapter_id).join(format!("{index}{PAGE_EXT}")), bytes)
    }

    pub fn make_chapter_dir(&self, manga_id: i64, chapter_id: i64) -> AppResult<()> {
        Ok(fs::create_dir_all(self.chapter_dir(manga_id, chapter_id))?)
    }

    pub fn commit(&self, meta: &OfflineChapterMeta) -> AppResult<()> {
        write_atomic(&self.meta_path(meta.chapter.manga_id, meta.chapter.id), meta.encode().as_bytes())
    }

    pub fn sweep_temp(&self, manga_id: i64, chapter_id: i64) {
        for entry in fs::read_dir(self.chapter_dir(manga_id, chapter_id)).into_iter().flatten().flatten() {
            if entry.file_name().to_string_lossy().ends_with(SCRATCH_SUFFIX) {
                let _ = fs::remove_file(entry.path());
            }
        }
    }

    pub fn cover_path(&self, manga_id: i64) -> Option<PathBuf> {
        Some(self.manga_dir(manga_id).join(COVER)).filter(|p| p.is_file())
    }

    pub fn write_cover(&self, manga_id: i64, bytes: &[u8]) -> AppResult<()> {
        let dir = self.manga_dir(manga_id);
        fs::create_dir_all(&dir)?;
        write_atomic(&dir.join(COVER), bytes)
    }

    pub fn delete(&self, manga_id: i64, chapter_id: i64) {
        let _ = fs::remove_dir_all(self.chapter_dir(manga_id, chapter_id));
        let manga_dir = self.manga_dir(manga_id);
        if numbered(&manga_dir).is_empty() {
            let _ = fs::remove_dir_all(manga_dir);
        }
    }

    pub fn delete_series_if_empty(&self, manga_id: i64) {
        if self.chapters_of(manga_id).is_empty() {
            let _ = fs::remove_dir_all(self.manga_dir(manga_id));
        }
    }

    pub fn clear(&self) {
        let _ = fs::remove_dir_all(&self.root);
    }
}

fn numbered(dir: &Path) -> Vec<i64> {
    fs::read_dir(dir)
        .into_iter()
        .flatten()
        .flatten()
        .filter_map(|entry| entry.file_name().to_str().and_then(|name| name.parse::<i64>().ok()))
        .collect()
}

#[derive(Debug, Clone, serde::Serialize, specta::Type)]
pub struct OfflineChapterMeta {
    pub manga_title: String,
    pub page_count: i32,
    pub chapter: Chapter,
}

impl OfflineChapterMeta {
    pub fn encode(&self) -> String {
        let c = &self.chapter;
        [
            self.manga_title.clone(),
            self.page_count.to_string(),
            c.id.to_string(),
            c.url.clone(),
            c.name.clone(),
            c.upload_date.to_string(),
            format!("{:?}", c.chapter_number),
            c.scanlator.clone().unwrap_or_default(),
            c.manga_id.to_string(),
            c.read.to_string(),
            c.bookmarked.to_string(),
            c.last_page_read.to_string(),
            c.index.to_string(),
        ]
        .map(|field| field.replace('\n', " "))
        .join("\n")
    }

    pub fn decode(text: &str) -> Option<Self> {
        let f: Vec<&str> = text.split('\n').collect();
        if f.len() < FIELDS {
            return None;
        }
        let flag = |s: &str| s.eq_ignore_ascii_case("true");
        let page_count = f[1].parse().ok()?;
        Some(Self {
            manga_title: f[0].to_owned(),
            page_count,
            chapter: Chapter {
                id: f[2].parse().ok()?,
                url: f[3].to_owned(),
                name: f[4].to_owned(),
                upload_date: f[5].parse().ok()?,
                chapter_number: f[6].parse().ok()?,
                scanlator: Some(f[7].to_owned()).filter(|s| !s.is_empty()),
                manga_id: f[8].parse().ok()?,
                read: flag(f[9]),
                bookmarked: flag(f[10]),
                last_page_read: f[11].parse().ok()?,
                index: f[12].parse().ok()?,
                fetched_at: 0,
                real_url: None,
                page_count: Some(page_count),
                last_read_at: None,
                downloaded: false,
                meta: ChapterMeta::default(),
            },
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::files::TestDir;

    fn chapter(id: i64, manga_id: i64, index: i32) -> Chapter {
        Chapter {
            id,
            url: "/c".into(),
            name: format!("Chapter\n{index}"),
            upload_date: 1_700_000_000_000,
            chapter_number: 16.5,
            scanlator: None,
            manga_id,
            read: false,
            bookmarked: true,
            last_page_read: 3,
            index,
            fetched_at: 9,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: false,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn meta_round_trips_in_the_android_layout() {
        let meta = OfflineChapterMeta { manga_title: "Iron Petal".into(), page_count: 7, chapter: chapter(12, 3, 4) };
        let text = meta.encode();
        assert_eq!(text.lines().count(), FIELDS);
        assert_eq!(text.lines().nth(6), Some("16.5"));
        let back = OfflineChapterMeta::decode(&text).unwrap();
        assert_eq!(back.chapter.name, "Chapter 4");
        assert_eq!((back.page_count, back.chapter.page_count, back.chapter.bookmarked), (7, Some(7), true));
        assert_eq!(back.chapter.scanlator, None);
        assert!(OfflineChapterMeta::decode("a\nb").is_none());
        let kotlin = "T\n2\n5\n/u\nCh 1\n0\n1.0\nGroup\n3\nfalse\nfalse\n0\n1";
        assert_eq!(OfflineChapterMeta::decode(kotlin).unwrap().chapter.scanlator.as_deref(), Some("Group"));
    }

    #[test]
    fn a_chapter_counts_once_its_meta_is_committed_and_deleting_the_last_drops_the_title() {
        let dir = TestDir::new("offline-store");
        let store = OfflineChapterStore::new(dir.join("offline_chapters"));
        assert!(store.write_page(3, 12, 0, b"page").is_err());
        assert!(!dir.join("offline_chapters").join("3").exists());
        store.make_chapter_dir(3, 12).unwrap();
        store.write_page(3, 12, 0, b"page").unwrap();
        store.write_cover(3, b"cover").unwrap();
        assert!(!store.is_downloaded(3, 12));
        assert!(store.has_page(3, 12, 0) && !store.has_page(3, 12, 1));
        store.commit(&OfflineChapterMeta { manga_title: "T".into(), page_count: 1, chapter: chapter(12, 3, 1) }).unwrap();
        assert!(store.is_downloaded(3, 12));
        assert_eq!(store.all().len(), 1);
        assert_eq!(store.chapters_of(3).len(), 1);
        assert!(store.size_bytes() > 9);
        store.delete(3, 12);
        assert!(store.cover_path(3).is_none());
        assert!(store.all().is_empty());
    }
}
