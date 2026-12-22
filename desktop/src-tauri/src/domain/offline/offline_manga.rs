use serde::Serialize;

use super::offline_chapter_store::OfflineChapterMeta;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct OfflineManga {
    pub id: i64,
    pub title: String,
    pub cover: Option<String>,
    pub chapters: Vec<OfflineChapterMeta>,
}

pub fn group_by_manga(metas: Vec<OfflineChapterMeta>, cover_of: impl Fn(i64) -> Option<String>) -> Vec<OfflineManga> {
    let mut groups: std::collections::BTreeMap<i64, Vec<OfflineChapterMeta>> = std::collections::BTreeMap::new();
    for meta in metas {
        groups.entry(meta.chapter.manga_id).or_default().push(meta);
    }
    let mut series: Vec<OfflineManga> = groups
        .into_iter()
        .map(|(id, mut chapters)| {
            chapters.sort_by_key(|m| m.chapter.index);
            let title = chapters.first().map(|m| m.manga_title.as_str()).filter(|t| !t.trim().is_empty()).map_or_else(|| id.to_string(), str::to_owned);
            OfflineManga { id, title, cover: cover_of(id), chapters }
        })
        .collect();
    series.sort_by_key(|m| m.title.to_lowercase());
    series
}
