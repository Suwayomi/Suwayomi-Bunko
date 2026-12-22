use std::sync::Arc;

use futures_util::stream::{self, StreamExt};
use icu_normalizer::{ComposingNormalizerBorrowed, DecomposingNormalizerBorrowed};
use icu_properties::props::{GeneralCategory, GeneralCategoryGroup};
use icu_properties::CodePointMapData;
use serde::Serialize;

use crate::domain::chapter::service::chapter_repository::ChapterRepository;
use crate::domain::manga::model::manga::Manga;
use crate::domain::source::interactor::get_search_manga::GetSearchManga;
use crate::core::flow::logged;
use crate::error::{AppError, AppResult};

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct MigrationMatch {
    pub manga: Manga,
    pub chapter_count: i32,
    pub latest_chapter: Option<f32>,
    pub latest_upload: Option<i64>,
}

const PARALLEL_SOURCES: usize = 3;
const THRESHOLD: f32 = 0.8;
const BRACKET_WEIGHT: f32 = 0.95;
const SUBTITLE_WEIGHT: f32 = 0.9;
const OPENERS: [char; 6] = ['(', '[', '{', '【', '〔', '〖'];
const CLOSERS: [char; 6] = [')', ']', '}', '】', '〕', '〗'];
const SUBTITLE_MARKS: [&str; 6] = [": ", " - ", " – ", " — ", "~", "〜"];

pub struct FindMigrationMatch {
    get_search_manga: Arc<GetSearchManga>,
    chapter_repository: Arc<dyn ChapterRepository>,
}

impl FindMigrationMatch {
    pub fn new(get_search_manga: Arc<GetSearchManga>, chapter_repository: Arc<dyn ChapterRepository>) -> Self {
        Self { get_search_manga, chapter_repository }
    }

    pub async fn r#await(
        &self,
        title: &str,
        source_id: &str,
        source_ids: Vec<String>,
        keywords: &str,
        by_chapter_number: bool,
    ) -> AppResult<Option<MigrationMatch>> {
        let search = self.find(title, source_id, source_ids, keywords, by_chapter_number);
        logged(search, || format!("Failed to find a migration match for {title}")).await
    }

    async fn find(
        &self,
        title: &str,
        source_id: &str,
        source_ids: Vec<String>,
        keywords: &str,
        by_chapter_number: bool,
    ) -> AppResult<Option<MigrationMatch>> {
        let queries = search_queries(title, keywords);
        let title = title_key(title);
        let mut sources: Vec<String> = Vec::new();
        for id in source_ids {
            if id != source_id && !sources.contains(&id) {
                sources.push(id);
            }
        }
        let (queries, title) = (&queries, &title);
        let mut found = stream::iter(sources)
            .map(|source_id| async move { self.candidate(&source_id, queries, title).await })
            .buffered(PARALLEL_SOURCES);
        let mut best: Option<MigrationMatch> = None;
        let mut failure: Option<AppError> = None;
        while let Some(next) = found.next().await {
            match next {
                Ok(Some(next)) if !by_chapter_number => return Ok(Some(next)),
                Ok(Some(next)) => best = Some(more_chapters(best, next)),
                Ok(None) => {}
                Err(err) => {
                    failure.get_or_insert(err);
                }
            }
        }
        match (best, failure) {
            (None, Some(err)) => Err(err),
            (best, _) => Ok(best),
        }
    }

    async fn candidate(&self, source_id: &str, queries: &[String], title: &TitleKey) -> AppResult<Option<MigrationMatch>> {
        match self.best_match(source_id, queries, title).await? {
            Some(manga) => self.with_chapters(manga).await.map(Some),
            None => Ok(None),
        }
    }

    async fn best_match(&self, source_id: &str, queries: &[String], title: &TitleKey) -> AppResult<Option<Manga>> {
        for query in queries {
            let page = self.get_search_manga.r#await(source_id, 1, Some(query), None).await?;
            let mut best: Option<(Manga, f32)> = None;
            for manga in page.manga_list {
                let score = score(title, &title_key(&manga.title));
                if score >= THRESHOLD && best.as_ref().is_none_or(|(_, top)| score > *top) {
                    best = Some((manga, score));
                }
            }
            if let Some((manga, _)) = best {
                return Ok(Some(manga));
            }
        }
        Ok(None)
    }

    async fn with_chapters(&self, manga: Manga) -> AppResult<MigrationMatch> {
        let chapters = self.chapter_repository.fetch_chapters(manga.id).await?;
        Ok(MigrationMatch {
            chapter_count: i32::try_from(chapters.len()).unwrap_or(i32::MAX),
            latest_chapter: chapters.iter().map(|c| c.chapter_number).filter(|n| *n >= 0.0).reduce(f32::max),
            latest_upload: chapters.iter().map(|c| c.upload_date).max().filter(|at| *at > 0),
            manga,
        })
    }
}

fn more_chapters(best: Option<MigrationMatch>, next: MigrationMatch) -> MigrationMatch {
    let rank = |m: &MigrationMatch| (m.latest_chapter.unwrap_or(-1.0), m.latest_upload.unwrap_or(0));
    match best {
        Some(best) if rank(&next).partial_cmp(&rank(&best)) != Some(std::cmp::Ordering::Greater) => best,
        _ => next,
    }
}

#[derive(Debug, Clone, PartialEq)]
struct TitleKey {
    literal: String,
    full: String,
    main: String,
}

fn category(c: char) -> GeneralCategory {
    CodePointMapData::<GeneralCategory>::new().get(c)
}

fn is_word(c: char) -> bool {
    GeneralCategoryGroup::Letter.union(GeneralCategoryGroup::Mark).union(GeneralCategoryGroup::Number).contains(category(c))
}

fn has_word(text: &str) -> bool {
    text.chars().any(|c| GeneralCategoryGroup::Letter.union(GeneralCategoryGroup::Number).contains(category(c)))
}

fn is_space(c: char) -> bool {
    matches!(c, '\t' | '\n' | '\u{B}' | '\u{C}' | '\r') || GeneralCategoryGroup::Separator.contains(category(c))
}

pub fn without_brackets(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut depth = 0usize;
    let mut start = 0;
    for c in text.chars() {
        if OPENERS.contains(&c) {
            if depth == 0 {
                start = out.len();
            }
            depth += 1;
            out.push(c);
        } else if CLOSERS.contains(&c) && depth > 0 {
            depth -= 1;
            out.push(c);
            if depth == 0 {
                out.truncate(start);
                out.push(' ');
            }
        } else {
            out.push(c);
        }
    }
    out
}

fn clean(title: &str) -> String {
    let folded = ComposingNormalizerBorrowed::new_nfkc().normalize(title);
    let bare = without_brackets(&folded);
    let kept = if has_word(&bare) { bare.as_str() } else { folded.as_ref() };
    kept.split(is_space).filter(|part| !part.is_empty()).collect::<Vec<_>>().join(" ")
}

fn main_title(clean: &str) -> Option<&str> {
    let at = SUBTITLE_MARKS.iter().filter_map(|mark| clean.find(mark)).min()?;
    let head = clean[..at].trim_end_matches(' ');
    has_word(head).then_some(head)
}

fn key(text: &str) -> String {
    let stripped: String = DecomposingNormalizerBorrowed::new_nfkd()
        .normalize(text)
        .chars()
        .filter(|c| !('\u{0300}'..='\u{036F}').contains(c))
        .collect();
    let lowered = ComposingNormalizerBorrowed::new_nfkc().normalize(&stripped).to_lowercase();
    let mut out = String::with_capacity(lowered.len());
    let mut separator = false;
    for c in lowered.chars() {
        if is_word(c) {
            if separator && !out.is_empty() {
                out.push(' ');
            }
            separator = false;
            out.push(c);
        } else {
            separator = true;
        }
    }
    out
}

fn title_key(title: &str) -> TitleKey {
    let clean = clean(title);
    let full = key(&clean);
    TitleKey { literal: key(title), main: main_title(&clean).map_or_else(|| full.clone(), key), full }
}

fn search_queries(title: &str, keywords: &str) -> Vec<String> {
    let clean = clean(title);
    let with = |text: &str| format!("{text} {keywords}").trim().to_owned();
    let mut queries = vec![with(&clean)];
    if let Some(main) = main_title(&clean).map(with) {
        if !queries.contains(&main) {
            queries.push(main);
        }
    }
    queries
}

fn score(a: &TitleKey, b: &TitleKey) -> f32 {
    if a.literal.is_empty() || b.literal.is_empty() {
        return 0.0;
    }
    similarity(&a.literal, &b.literal)
        .max(BRACKET_WEIGHT * similarity(&a.full, &b.full))
        .max(SUBTITLE_WEIGHT * similarity(&a.main, &b.main))
}

fn similarity(a: &str, b: &str) -> f32 {
    if a == b {
        return 1.0;
    }
    let longest = a.chars().count().max(b.chars().count());
    1.0 - distance(a, b) as f32 / longest as f32
}

fn distance(a: &str, b: &str) -> usize {
    let b: Vec<char> = b.chars().collect();
    let mut previous: Vec<usize> = (0..=b.len()).collect();
    let mut current = vec![0; b.len() + 1];
    for (i, x) in a.chars().enumerate() {
        current[0] = i + 1;
        for (j, y) in b.iter().enumerate() {
            current[j + 1] = (previous[j + 1] + 1).min(current[j] + 1).min(previous[j] + usize::from(x != *y));
        }
        std::mem::swap(&mut previous, &mut current);
    }
    previous[b.len()]
}

#[cfg(test)]
mod tests {
    use std::path::{Path, PathBuf};

    use serde::{Deserialize, Serialize};

    use super::{distance, key, score, search_queries, similarity, title_key, TitleKey, THRESHOLD};

    fn matched(a: &str, b: &str) -> f32 {
        score(&title_key(a), &title_key(b))
    }

    #[test]
    fn keys_fold_accents_case_widths_and_separators() {
        assert_eq!(key("Pokémon: Adventures!"), "pokemon adventures");
        assert_eq!(key("  Re:Zero -- Starting Life "), "re zero starting life");
        assert_eq!(key("ÇA_va"), "ca va");
        assert_eq!(key("進撃の巨人"), "進撃の巨人");
        assert_eq!(key("ＯＮＥ ＰＩＥＣＥ"), "one piece");
        assert_eq!(key("ｶﾞﾝﾀﾞﾑ"), "ガンダム");
        assert_eq!(key("Ｅランク冒険者"), "eランク冒険者");
    }

    #[test]
    fn keeps_whole_clusters_in_other_scripts() {
        assert_eq!(key("ガンダム"), "ガンダム");
        assert_eq!(key("\u{30AB}\u{3099}ンタ\u{3099}ム"), "ガンダム");
        assert_eq!(key("나 혼자만 레벨업"), "나 혼자만 레벨업");
        assert_eq!(key("हिन्दी"), "हिन्दी");
        assert_eq!(key("ดาบพิฆาต"), "ดาบพิฆาต");
        assert_eq!(key("Spy×Family 💕"), "spy family");
        assert_eq!(key("ΟΔΥΣΣΕΥΣ"), "οδυσσευς");
    }

    #[test]
    fn brackets_and_subtitles() {
        let k = title_key("[Some Group] Solo Leveling (Official) - Ragnarok");
        assert_eq!((k.full.as_str(), k.main.as_str()), ("solo leveling ragnarok", "solo leveling"));
        assert_eq!(title_key("【推しの子】").full, "推しの子");
        assert_eq!(title_key("Title [Group (EN)] Extra").full, "title extra");
        assert_eq!(title_key("Title (Official").full, "title official");
        assert_eq!(title_key("Re:Zero").main, "re zero");
        assert!(matched("[Group] Solo Leveling", "Solo Leveling") >= THRESHOLD);
        assert!(matched("Kaguya-sama: Love Is War", "Kaguya-sama") >= THRESHOLD);
        assert!(matched("One Piece", "One Piece") > matched("One Piece", "One Piece (Novel)"));
        assert!(matched("One Piece", "One Piece (Novel)") > matched("One Piece", "One Piece: Episode A"));
        assert!(matched("Re:Zero", "Re:Monster") < THRESHOLD);
        assert!(matched("Berserk", "Berserk of Gluttony") < THRESHOLD);
    }

    #[test]
    fn searches_the_clean_title_then_the_main_title() {
        assert_eq!(search_queries("[Group] Solo Leveling", ""), ["Solo Leveling"]);
        assert_eq!(search_queries("Kaguya-sama: Love Is War", "manga"), ["Kaguya-sama: Love Is War manga", "Kaguya-sama manga"]);
        assert_eq!(search_queries("【推しの子】", ""), ["【推しの子】"]);
    }

    #[test]
    fn scores_titles_like_the_android_client() {
        assert_eq!(distance("kitten", "sitting"), 3);
        assert_eq!(similarity("same", "same"), 1.0);
        assert!(matched("One Piece", "One-Piece") >= THRESHOLD);
        assert_eq!(similarity("", "abc"), 0.0);
        assert!(similarity("abcde", "abcdf") >= THRESHOLD);
        assert!(similarity("abcd", "abce") < THRESHOLD);
        assert_eq!(similarity("𠮷野家", "吉野家"), 1.0 - 1.0 / 3.0);
        assert!(matched("ガンダム", "カンタム") < THRESHOLD);
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Fixture {
        about: String,
        threshold: f32,
        bracket_weight: f32,
        subtitle_weight: f32,
        cases: Vec<Case>,
        queries: Vec<Queries>,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Key {
        literal: String,
        full: String,
        main: String,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Case {
        name: String,
        a: String,
        b: String,
        a_key: Key,
        b_key: Key,
        score: f32,
        matches: bool,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Queries {
        title: String,
        keywords: String,
        queries: Vec<String>,
    }

    fn pairs() -> Vec<(&'static str, &'static str, &'static str)> {
        vec![
            ("latin diacritics", "Pokémon: Adventures!", "Pokemon Adventures"),
            ("cedilla and underscore", "ÇA_va", "ca va"),
            ("punctuation and separators", "Re:Zero −− Starting Life", "Re:Zero - Starting Life"),
            ("symbol between words", "Spy×Family", "SPY x FAMILY"),
            ("emoji", "Love 💕 Story", "Love Story"),
            ("fullwidth latin", "ＯＮＥ ＰＩＥＣＥ", "One Piece"),
            ("fullwidth letter in japanese", "Ｅランク冒険者、実は世界最強", "Eランク冒険者、実は世界最強"),
            ("halfwidth katakana", "ｶﾞﾝﾀﾞﾑ", "ガンダム"),
            ("kana with dakuten", "ガンダム", "カンタム"),
            ("decomposed kana", "\u{30AB}\u{3099}ンタ\u{3099}ム", "ガンダム"),
            ("hangul", "나 혼자만 레벨업", "나 혼자만 레벨 업"),
            ("devanagari", "हिन्दी कॉमिक", "हिंदी कॉमिक"),
            ("thai", "ดาบพิฆาตอสูร", "ดาบพิฆาต อสูร"),
            ("greek final sigma", "ΟΔΥΣΣΕΥΣ", "Οδυσσευς"),
            ("cjk extension b", "𠮷野家", "吉野家"),
            ("group tag before the title", "[Some Scans] Solo Leveling", "Solo Leveling"),
            ("tags on both sides", "Solo Leveling [Colored]", "(Official) Solo Leveling"),
            ("group tag and a typo", "[Some Scans] The Beginning After the End", "The Begining After The End"),
            ("nested brackets", "Title [Group (EN)] Extra", "Title Extra"),
            ("unclosed bracket", "Title (Official", "Title Official"),
            ("only brackets", "【推しの子】", "推しの子"),
            ("fullwidth brackets", "［Group］ Blue Box", "Blue Box"),
            ("subtitle after a colon", "Kaguya-sama: Love Is War", "Kaguya-sama"),
            ("subtitle after a dash", "Re:Zero - Starting Life in Another World", "Re:Zero"),
            ("japanese wave-dash subtitle", "ダンジョン飯 〜ワールドガイド〜", "ダンジョン飯"),
            ("colon without a space is no subtitle", "Re:Zero", "Re:Monster"),
            ("exact title", "One Piece", "One Piece"),
            ("bracketed format tag", "One Piece", "One Piece (Novel)"),
            ("spin-off subtitle", "One Piece", "One Piece: Episode A"),
            ("right at the threshold", "abcde", "abcdf"),
            ("just under the threshold", "abcd", "abce"),
            ("a longer title", "Berserk", "Berserk of Gluttony"),
            ("empty", "", ""),
            ("empty against a title", "", "abc"),
            ("punctuation only", "!!!", "?"),
        ]
    }

    fn queries() -> Vec<(&'static str, &'static str)> {
        vec![
            ("[Some Scans] Solo Leveling", ""),
            ("Kaguya-sama: Love Is War", ""),
            ("Kaguya-sama: Love Is War", "manga"),
            ("【推しの子】", ""),
            ("ＯＮＥ ＰＩＥＣＥ (Official)", ""),
            ("Pokémon  Adventures", ""),
            ("ダンジョン飯 〜ワールドガイド〜", ""),
            ("Re:Zero", ""),
            ("", "keyword"),
        ]
    }

    fn fixture_key(k: TitleKey) -> Key {
        Key { literal: k.literal, full: k.full, main: k.main }
    }

    fn build() -> Fixture {
        Fixture {
            about: "Shared by the desktop (domain/manga/interactor/find_migration_match.rs) and Android \
                    (FindMigrationMatch) tests. A title's key: literal = key(title), \
                    full = key(clean(title)), main = key(the clean title before its first subtitle mark) or full. \
                    clean: NFKC, drop bracketed segments (unless nothing is left), collapse spaces. key: NFKD, drop \
                    U+0300..U+036F, NFKC, lowercase, runs outside L, M, N become one space, trim. score = \
                    0 if either literal key is empty, else max(sim(literal), bracket_weight * sim(full), subtitle_weight * \
                    sim(main)) as 32-bit floats, \
                    sim = 1 - levenshtein / longer length in code points (1 when equal); matches = score >= \
                    threshold. Characters are Unicode 13 or older (Java 17 and ICU4X may differ on newer ones). \
                    Regenerate: BUNKO_WRITE_FIXTURES=1 cargo test --lib find_migration_match"
                .to_owned(),
            threshold: THRESHOLD,
            bracket_weight: super::BRACKET_WEIGHT,
            subtitle_weight: super::SUBTITLE_WEIGHT,
            cases: pairs()
                .into_iter()
                .map(|(name, a, b)| {
                    let (ka, kb) = (title_key(a), title_key(b));
                    let score = score(&ka, &kb);
                    Case {
                        name: name.to_owned(),
                        a: a.to_owned(),
                        b: b.to_owned(),
                        a_key: fixture_key(ka),
                        b_key: fixture_key(kb),
                        score,
                        matches: score >= THRESHOLD,
                    }
                })
                .collect(),
            queries: queries()
                .into_iter()
                .map(|(title, keywords)| Queries {
                    title: title.to_owned(),
                    keywords: keywords.to_owned(),
                    queries: search_queries(title, keywords),
                })
                .collect(),
        }
    }

    fn fixture_path() -> PathBuf {
        Path::new(env!("CARGO_MANIFEST_DIR")).join("../tools/fixtures/migration-match.json")
    }

    #[test]
    fn the_shared_fixture_is_current() {
        let fresh = build();
        let text = serde_json::to_string_pretty(&fresh).unwrap_or_default() + "\n";
        if std::env::var_os("BUNKO_WRITE_FIXTURES").is_some() {
            assert!(std::fs::write(fixture_path(), &text).is_ok());
        }
        let current = std::fs::read_to_string(fixture_path()).unwrap_or_default();
        assert!(
            current == text,
            "tools/fixtures/migration-match.json is stale; run BUNKO_WRITE_FIXTURES=1 cargo test --lib \
             find_migration_match"
        );
        let parsed: Fixture = serde_json::from_str(&current).unwrap_or_else(|_| build());
        assert_eq!(parsed, fresh);
    }

    #[test]
    fn the_fixture_covers_every_case() {
        let fixture = build();
        let case = |name: &str| fixture.cases.iter().find(|c| c.name == name);
        let matches = |name: &str| case(name).is_some_and(|c| c.matches);
        let score = |name: &str| case(name).map_or(-1.0, |c| c.score);
        assert!(case("right at the threshold").is_some_and(|c| c.matches && c.score == THRESHOLD));
        assert!(!matches("just under the threshold"));
        assert!(case("kana with dakuten").is_some_and(|c| !c.matches && c.a_key.full == "ガンダム"));
        assert!(case("decomposed kana").is_some_and(|c| c.score == 1.0));
        assert!(case("cjk extension b").is_some_and(|c| c.score == 1.0 - 1.0 / 3.0));
        for name in [
            "fullwidth latin",
            "fullwidth letter in japanese",
            "halfwidth katakana",
            "group tag before the title",
            "tags on both sides",
            "group tag and a typo",
            "only brackets",
            "fullwidth brackets",
            "subtitle after a colon",
            "subtitle after a dash",
            "japanese wave-dash subtitle",
        ] {
            assert!(matches(name), "{name}");
        }
        assert!(!matches("colon without a space is no subtitle"));
        assert!(!matches("a longer title"));
        assert!(["empty", "empty against a title", "punctuation only"].iter().all(|name| score(name) == 0.0));
        assert!(score("exact title") > score("bracketed format tag"));
        assert!(score("bracketed format tag") > score("spin-off subtitle"));
    }
}
