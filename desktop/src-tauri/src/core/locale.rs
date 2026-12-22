use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::sync::{Arc, LazyLock, Mutex, PoisonError};
use std::time::SystemTime;

use serde::Serialize;
use tokio::sync::watch;

use crate::core::mirror::Mirror;
use crate::state::AppSettings;

pub const SOURCE_LANGUAGE: &str = "en";
const META_KEY: &str = "_meta";

static BUNDLED: &[(&str, &str)] = include!(concat!(env!("OUT_DIR"), "/bundled_locales.rs"));

#[derive(Debug, Clone, Serialize, PartialEq, Eq, specta::Type)]
pub struct LanguageMeta {
    pub code: String,
    pub name: String,
}

#[derive(Debug, Default, Clone)]
struct Catalog {
    name: Option<String>,
    strings: BTreeMap<String, String>,
}

fn parse(raw: &str) -> Option<Catalog> {
    let obj = serde_json::from_str::<serde_json::Value>(raw).ok()?;
    let obj = obj.as_object()?;
    let name = obj
        .get(META_KEY)
        .and_then(|m| m.get("name"))
        .and_then(|n| n.as_str())
        .map(str::to_owned);
    let strings = obj
        .iter()
        .filter(|(k, _)| k.as_str() != META_KEY)
        .filter_map(|(k, v)| Some((k.clone(), v.as_str().filter(|s| !s.is_empty())?.to_owned())))
        .collect();
    Some(Catalog { name, strings })
}

fn canonical(code: &str) -> String {
    code.trim().replace('_', "-").to_ascii_lowercase()
}

type Catalogs = BTreeMap<String, (String, Catalog)>;

type Stamp = (PathBuf, Option<SystemTime>, u64);

struct UserCatalogs {
    stamps: Vec<Stamp>,
    all: Arc<Catalogs>,
}

static BUNDLED_CATALOGS: LazyLock<Arc<Catalogs>> = LazyLock::new(|| Arc::new(merged(&[])));

static USER_CATALOGS: Mutex<BTreeMap<PathBuf, UserCatalogs>> = Mutex::new(BTreeMap::new());

fn merged(user_files: &[Stamp]) -> Catalogs {
    let mut all = Catalogs::new();
    let mut add = |code: &str, cat: Catalog| {
        let slot = all
            .entry(canonical(code))
            .or_insert_with(|| (code.to_owned(), Catalog::default()));
        if cat.name.is_some() {
            slot.1.name = cat.name;
        }
        slot.1.strings.extend(cat.strings);
    };
    for (code, raw) in BUNDLED {
        if let Some(cat) = parse(raw) {
            add(code, cat);
        }
    }
    for (path, _, _) in user_files {
        let code = path.file_stem().and_then(|s| s.to_str());
        if let (Some(code), Ok(raw)) = (code, std::fs::read_to_string(path)) {
            if let Some(cat) = parse(&raw) {
                add(code, cat);
            }
        }
    }
    all
}

fn user_files(dir: &Path) -> Vec<Stamp> {
    let mut files: Vec<Stamp> = std::fs::read_dir(dir)
        .into_iter()
        .flatten()
        .flatten()
        .filter(|entry| entry.path().extension().is_some_and(|x| x == "json"))
        .map(|entry| {
            let meta = entry.metadata().ok();
            (entry.path(), meta.as_ref().and_then(|m| m.modified().ok()), meta.map_or(0, |m| m.len()))
        })
        .collect();
    files.sort();
    files
}

fn load_all(user_dir: Option<&Path>) -> Arc<Catalogs> {
    let Some(dir) = user_dir else {
        return Arc::clone(&BUNDLED_CATALOGS);
    };
    let stamps = user_files(dir);
    if stamps.is_empty() {
        return Arc::clone(&BUNDLED_CATALOGS);
    }
    let mut cached = USER_CATALOGS.lock().unwrap_or_else(PoisonError::into_inner);
    if let Some(hit) = cached.get(dir).filter(|c| c.stamps == stamps) {
        return Arc::clone(&hit.all);
    }
    let all = Arc::new(merged(&stamps));
    cached.insert(dir.to_owned(), UserCatalogs { stamps, all: Arc::clone(&all) });
    all
}

pub fn languages(user_dir: Option<&Path>) -> Vec<LanguageMeta> {
    let mut out: Vec<LanguageMeta> = load_all(user_dir)
        .values()
        .map(|(code, cat)| LanguageMeta {
            name: cat.name.clone().unwrap_or_else(|| code.clone()),
            code: code.clone(),
        })
        .collect();
    out.sort_by_key(|l| (l.code != SOURCE_LANGUAGE, l.code.to_ascii_lowercase()));
    out
}

fn chain(code: &str) -> Vec<String> {
    let want = canonical(code);
    let base = want.split_once('-').map(|(b, _)| b.to_owned());
    [Some(want), base, Some(SOURCE_LANGUAGE.to_owned())].into_iter().flatten().collect()
}

pub fn resolve(code: &str, user_dir: Option<&Path>) -> String {
    let all = load_all(user_dir);
    chain(code)
        .iter()
        .find_map(|c| all.get(c))
        .map_or_else(|| SOURCE_LANGUAGE.to_owned(), |(name, _)| name.clone())
}

pub fn strings(code: &str, user_dir: Option<&Path>) -> BTreeMap<String, String> {
    let all = load_all(user_dir);
    let mut seen = Vec::new();
    let mut out = BTreeMap::new();
    for c in chain(code).iter().rev() {
        if seen.contains(c) {
            continue;
        }
        seen.push(c.clone());
        if let Some((_, cat)) = all.get(c) {
            out.extend(cat.strings.iter().map(|(k, v)| (k.clone(), v.clone())));
        }
    }
    out
}

#[derive(Debug, Clone)]
pub struct Text {
    code: String,
    strings: Arc<BTreeMap<String, String>>,
}

impl Text {
    pub fn english() -> Self {
        Self::of(SOURCE_LANGUAGE, None)
    }

    fn of(code: &str, user_dir: Option<&Path>) -> Self {
        Self { code: code.to_owned(), strings: Arc::new(strings(code, user_dir)) }
    }

    pub fn code(&self) -> &str {
        &self.code
    }

    pub fn get(&self, key: &str) -> String {
        self.strings.get(key).cloned().unwrap_or_else(|| key.to_owned())
    }

    pub fn fill(&self, key: &str, vars: &[(&str, &str)]) -> String {
        vars.iter().fold(self.get(key), |out, (name, value)| out.replace(&format!("{{{name}}}"), value))
    }
}

pub struct UiText {
    user_dir: PathBuf,
    wanted: Mirror<String>,
}

impl UiText {
    pub fn new(settings: &AppSettings, user_dir: PathBuf) -> Self {
        Self { user_dir, wanted: Mirror::new(settings, |s| s.language.clone()) }
    }

    pub fn update(&self, settings: &AppSettings) {
        self.wanted.update(settings);
    }

    pub fn subscribe(&self) -> watch::Receiver<String> {
        self.wanted.subscribe()
    }

    pub fn user_dir(&self) -> &Path {
        &self.user_dir
    }

    pub fn code(&self) -> String {
        let wanted = self.wanted.get();
        let wanted = if wanted.is_empty() { system_language() } else { wanted };
        resolve(&wanted, Some(&self.user_dir))
    }

    pub fn text(&self) -> Text {
        Text::of(&self.code(), Some(&self.user_dir))
    }
}

pub fn system_language() -> String {
    crate::platform::os::system_language().unwrap_or_else(|| SOURCE_LANGUAGE.to_owned())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tmp(name: &str) -> crate::core::files::TestDir {
        crate::core::files::TestDir::new(&format!("locale-{name}"))
    }

    #[test]
    fn english_is_bundled_and_listed_first() {
        let langs = languages(None);
        assert_eq!(langs[0].code, "en");
        assert!(!strings("en", None).is_empty());
    }

    #[test]
    fn text_fills_its_language_and_falls_back_to_the_key() {
        let d = tmp("text");
        std::fs::write(d.join("zz.json"), r#"{"Chapter {number}":"Kapitel {number}"}"#).unwrap();
        let mut settings = AppSettings { language: "zz".to_owned(), ..AppSettings::default() };
        let ui = UiText::new(&settings, d.to_path_buf());
        let text = ui.text();
        assert_eq!(text.code(), "zz");
        assert_eq!(text.fill("Chapter {number}", &[("number", "12")]), "Kapitel 12");
        assert_eq!(text.get("Browsing the library"), "Browsing the library");
        assert_eq!(text.get("no such key"), "no such key");

        let changes = ui.subscribe();
        settings.language = "en".to_owned();
        ui.update(&settings);
        assert!(changes.has_changed().unwrap());
        assert_eq!(ui.text().fill("Chapter {number}", &[("number", "12")]), "Chapter 12");
    }

    #[test]
    fn unknown_language_falls_back_to_english() {
        assert_eq!(strings("xx-YY", None), strings("en", None));
        assert_eq!(resolve("xx-YY", None), "en");
        assert_eq!(resolve("", None), "en");
    }

    #[test]
    fn resolve_keeps_a_language_that_has_a_catalog() {
        let d = tmp("resolve");
        std::fs::write(d.join("zz.json"), r#"{"Library":"base"}"#).unwrap();
        assert_eq!(resolve("zz", Some(&d)), "zz");
        assert_eq!(resolve("ZZ_hant", Some(&d)), "zz");
        assert_eq!(resolve("en", Some(&d)), "en");
    }

    #[test]
    fn user_file_adds_a_language_without_a_rebuild() {
        let d = tmp("add");
        std::fs::write(
            d.join("tlh.json"),
            r#"{"_meta":{"name":"tlhIngan"},"Library":"mach"}"#,
        )
        .unwrap();
        assert!(languages(Some(&d)).iter().any(|l| l.code == "tlh" && l.name == "tlhIngan"));
        let s = strings("tlh", Some(&d));
        assert_eq!(s["Library"], "mach");
        assert_eq!(s.get("Settings"), strings("en", None).get("Settings"));
    }

    #[test]
    fn a_changed_user_file_is_read_again() {
        let d = tmp("changed");
        std::fs::write(d.join("zz.json"), r#"{"Library":"old"}"#).unwrap();
        assert_eq!(strings("zz", Some(&d))["Library"], "old");
        assert!(Arc::ptr_eq(&load_all(Some(&d)), &load_all(Some(&d))));
        std::fs::write(d.join("zz.json"), r#"{"Library":"newer"}"#).unwrap();
        assert_eq!(strings("zz", Some(&d))["Library"], "newer");
        std::fs::remove_file(d.join("zz.json")).unwrap();
        assert_eq!(resolve("zz", Some(&d)), "en");
    }

    #[test]
    fn regional_code_layers_over_base_over_english() {
        let d = tmp("chain");
        std::fs::write(d.join("zz.json"), r#"{"Library":"base","Home":"base-home"}"#).unwrap();
        std::fs::write(d.join("zz-Hant.json"), r#"{"Library":"regional"}"#).unwrap();
        let s = strings("zz_hant", Some(&d));
        assert_eq!(s["Library"], "regional");
        assert_eq!(s["Home"], "base-home");
    }

    #[test]
    fn empty_value_does_not_shadow_fallback() {
        let d = tmp("empty");
        std::fs::write(d.join("zz.json"), r#"{"Library":""}"#).unwrap();
        assert_eq!(strings("zz", Some(&d))["Library"], strings("en", None)["Library"]);
    }

    #[test]
    fn only_json_files_are_catalogs() {
        let d = tmp("ext");
        let body = r#"{"Library":"x"}"#;
        for name in ["zz.json", "yy.txt", "xx", "ww.JSON"] {
            std::fs::write(d.join(name), body).unwrap();
        }
        let codes: Vec<String> = languages(Some(&d)).into_iter().map(|l| l.code).collect();
        assert!(codes.contains(&"zz".to_owned()));
        assert!(!codes.iter().any(|c| c == "yy" || c == "xx" || c == "ww"), "{codes:?}");
    }

    #[test]
    fn broken_file_is_ignored() {
        let d = tmp("broken");
        std::fs::write(d.join("zz.json"), "{not json").unwrap();
        assert!(!languages(Some(&d)).iter().any(|l| l.code == "zz"));
    }
}
