use serde::Serialize;

use crate::domain::chapter::model::chapter::Chapter;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
pub struct ChapterProgress {
    pub chapter_id: i64,
    pub manga_id: i64,
    pub read: Option<bool>,
    pub last_page_read: Option<i32>,
    pub page_offset: Option<i32>,
}

const SEPARATOR: char = '\t';
const FIELDS: usize = 5;

impl ChapterProgress {
    pub fn new(chapter_id: i64, manga_id: i64) -> Self {
        Self { chapter_id, manga_id, read: None, last_page_read: None, page_offset: None }
    }

    pub fn encode(&self) -> String {
        fn field<T: ToString>(value: Option<T>) -> String {
            value.map(|v| v.to_string()).unwrap_or_default()
        }
        [
            self.chapter_id.to_string(),
            self.manga_id.to_string(),
            field(self.read),
            field(self.last_page_read),
            field(self.page_offset),
        ]
        .join(&SEPARATOR.to_string())
    }

    pub fn decode(line: &str) -> Option<Self> {
        let f: Vec<&str> = line.split(SEPARATOR).collect();
        if f.len() != FIELDS {
            return None;
        }
        Some(Self {
            chapter_id: f[0].parse().ok()?,
            manga_id: f[1].parse().ok()?,
            read: match f[2] {
                "true" => Some(true),
                "false" => Some(false),
                _ => None,
            },
            last_page_read: f[3].parse().ok(),
            page_offset: f[4].parse().ok(),
        })
    }
}

pub fn with_progress(mut chapter: Chapter, progress: Option<&ChapterProgress>) -> Chapter {
    if let Some(progress) = progress {
        chapter.read = progress.read.unwrap_or(chapter.read);
        chapter.last_page_read = progress.last_page_read.unwrap_or(chapter.last_page_read);
        chapter.meta.bunko_page_offset = progress.page_offset.unwrap_or(chapter.meta.bunko_page_offset);
    }
    chapter
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn round_trips_the_android_queue_format() {
        let progress = ChapterProgress { read: Some(true), last_page_read: None, page_offset: Some(120), ..ChapterProgress::new(7, 3) };
        assert_eq!(progress.encode(), "7\t3\ttrue\t\t120");
        assert_eq!(ChapterProgress::decode(&progress.encode()), Some(progress));
        assert_eq!(ChapterProgress::decode("7\t3\ttrue"), None);
        assert_eq!(ChapterProgress::decode("x\t3\t\t\t"), None);
    }
}
