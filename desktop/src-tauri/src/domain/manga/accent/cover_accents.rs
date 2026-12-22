use std::collections::{BTreeMap, HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};
use tokio::sync::mpsc;

use super::cover_accent_file::{CachedAccent, CoverAccentFile};
use crate::core::axiom::MAX_TEXTURE_SIDE;
use crate::core::blocking::{blocking, blocking_result};
use crate::core::color::{self, to_hex};
use crate::core::cover_accent::{accent_scheme, create_scaled_bitmap, dominant_color, SAMPLE_SIZE};
use crate::core::once::StartOnce;
use crate::core::theme::{tinted_surfaces, Palette};
use crate::domain::manga::model::manga::Manga;
use crate::error::{AppError, AppResult};
use crate::events::Hub;

const SAMPLE_PAUSE: Duration = Duration::from_millis(25);
const KEPT_ACCENTS: usize = 2048;

#[derive(Debug, Clone, PartialEq, Eq, Deserialize, Serialize, specta::Type)]
pub struct MangaCover {
    pub id: i64,
    pub thumbnail_url: Option<String>,
    pub thumbnail_url_last_fetched: i64,
}

impl From<&Manga> for MangaCover {
    fn from(manga: &Manga) -> Self {
        Self {
            id: manga.id,
            thumbnail_url: manga.thumbnail_url.clone(),
            thumbnail_url_last_fetched: manga.thumbnail_url_last_fetched,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
pub struct CoverAccentScheme {
    pub primary: String,
    pub on_primary: String,
    pub primary_container: String,
    pub on_primary_container: String,
    pub surface_1: String,
    pub surface_2: String,
    pub surface_3: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type, tauri_specta::Event)]
pub struct CoverAccentsChanged {
    pub ids: Vec<i64>,
}

fn manga_cover_key(manga: &MangaCover) -> String {
    format!("{}-{}-{}", manga.id, manga.thumbnail_url.as_deref().unwrap_or("null"), manga.thumbnail_url_last_fetched)
}

fn java_string_hash(text: &str) -> i32 {
    text.encode_utf16().fold(0i32, |hash, unit| hash.wrapping_mul(31).wrapping_add(i32::from(unit)))
}

fn cover_hash(manga: &MangaCover) -> i32 {
    java_string_hash(&manga_cover_key(manga))
}

fn sample_size_for(width: u32, height: u32, target: u32) -> u32 {
    let mut size = 1u32;
    while width.max(height) / size.saturating_mul(2) >= target && size < 1 << 30 {
        size *= 2;
    }
    size
}

fn reduce(image: &image::RgbaImage, size: u32) -> image::RgbaImage {
    let (w, h) = ((image.width() / size).max(1), (image.height() / size).max(1));
    image::RgbaImage::from_fn(w, h, |x, y| {
        let mut sum = [0u32; 4];
        let mut n = 0;
        for sy in (y * size)..((y + 1) * size).min(image.height()) {
            for sx in (x * size)..((x + 1) * size).min(image.width()) {
                let p = image.get_pixel(sx, sy).0;
                (0..4).for_each(|c| sum[c] += u32::from(p[c]));
                n += 1;
            }
        }
        image::Rgba(sum.map(|s| u8::try_from((s + n / 2) / n.max(1)).unwrap_or(u8::MAX)))
    })
}

fn sample_cover(bytes: &[u8]) -> AppResult<Option<[u8; 3]>> {
    let mut reader = image::ImageReader::new(std::io::Cursor::new(bytes)).with_guessed_format()?;
    let side = u32::try_from(MAX_TEXTURE_SIDE).unwrap_or(u32::MAX);
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(side);
    limits.max_image_height = Some(side);
    reader.limits(limits);
    Ok(dominant_color_of(reader.decode()?.to_rgba8()))
}

fn dominant_color_of(image: image::RgbaImage) -> Option<[u8; 3]> {
    let size = sample_size_for(image.width(), image.height(), 64);
    let image = if size > 1 { reduce(&image, size) } else { image };
    let pixels = create_scaled_bitmap(image.as_raw(), image.width(), image.height(), SAMPLE_SIZE);
    dominant_color(&pixels)
}

fn argb_of(rgb: [u8; 3]) -> u32 {
    0xff00_0000 | u32::from(rgb[0]) << 16 | u32::from(rgb[1]) << 8 | u32::from(rgb[2])
}

fn rgb_of(argb: u32) -> [u8; 3] {
    let [_, r, g, b] = argb.to_be_bytes();
    [r, g, b]
}

type CachedCover = Box<dyn Fn(&MangaCover) -> Option<PathBuf> + Send + Sync>;

enum Request {
    Precache(Vec<MangaCover>),
    Cached(MangaCover),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum CoverSample {
    NotCached,
    Sampled(Option<[u8; 3]>),
}

#[derive(Default)]
struct Kept {
    accents: BTreeMap<i64, CachedAccent>,
    requested: HashSet<i64>,
}

#[derive(Default)]
struct Waiting {
    by_file: HashMap<PathBuf, MangaCover>,
    file_of: HashMap<i64, PathBuf>,
}

impl Waiting {
    fn wait(&mut self, file: PathBuf, manga: MangaCover) {
        if let Some(old) = self.file_of.insert(manga.id, file.clone()) {
            self.by_file.remove(&old);
        }
        self.by_file.insert(file, manga);
    }

    fn take(&mut self, file: &Path) -> Option<MangaCover> {
        let manga = self.by_file.remove(file)?;
        self.file_of.remove(&manga.id);
        Some(manga)
    }

    fn done(&mut self, manga_id: i64, file: &Path) {
        if self.file_of.get(&manga_id).is_some_and(|waiting| waiting == file) {
            self.take(file);
        }
    }
}

pub struct CoverAccents {
    file: Arc<CoverAccentFile>,
    cached_cover: CachedCover,
    events: Arc<Hub>,
    kept: Mutex<Kept>,
    waiting: Mutex<Waiting>,
    saving: tokio::sync::Mutex<()>,
    requests: mpsc::UnboundedSender<Request>,
    receiver: StartOnce<mpsc::UnboundedReceiver<Request>>,
}

impl CoverAccents {
    pub fn new(file: PathBuf, cached_cover: CachedCover, events: Arc<Hub>) -> Self {
        let (requests, receiver) = mpsc::unbounded_channel();
        Self {
            file: Arc::new(CoverAccentFile::new(file)),
            cached_cover,
            events,
            kept: Mutex::default(),
            waiting: Mutex::default(),
            saving: tokio::sync::Mutex::new(()),
            requests,
            receiver: StartOnce::new(receiver),
        }
    }

    fn lock(&self) -> MutexGuard<'_, Kept> {
        self.kept.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn waiting(&self) -> MutexGuard<'_, Waiting> {
        self.waiting.lock().unwrap_or_else(PoisonError::into_inner)
    }

    pub fn start(self: &Arc<Self>) {
        let Some(receiver) = self.receiver.claim() else {
            return;
        };
        let this = Arc::clone(self);
        tauri::async_runtime::spawn(async move {
            let file = Arc::clone(&this.file);
            let stored: BTreeMap<i64, CachedAccent> = blocking(move || file.load_or_empty()).await.unwrap_or_default();
            let ids: Vec<i64> = {
                let accents = &mut this.lock().accents;
                let ids = stored.keys().filter(|id| !accents.contains_key(id)).copied().collect();
                for (id, accent) in stored {
                    accents.entry(id).or_insert(accent);
                }
                ids
            };
            if !ids.is_empty() {
                this.events.publish(CoverAccentsChanged { ids });
            }
            this.sample_loop(receiver).await;
        });
    }

    pub fn precache(&self, manga: Vec<MangaCover>) {
        self.lock().requested.extend(manga.iter().map(|m| m.id));
        let _ = self.requests.send(Request::Precache(manga));
    }

    pub fn cover_cached(&self, file: &Path) {
        if let Some(manga) = self.waiting().take(file) {
            let _ = self.requests.send(Request::Cached(manga));
        }
    }

    fn is_current(&self, manga: &MangaCover) -> bool {
        self.lock().accents.get(&manga.id).is_some_and(|a| a.cover_hash == cover_hash(manga))
    }

    pub fn accent(&self, manga_id: i64) -> Option<[u8; 3]> {
        self.lock().accents.get(&manga_id).and_then(|a| a.argb).map(rgb_of)
    }

    pub fn scheme(&self, manga_id: i64, base: [&str; 4]) -> AppResult<Option<CoverAccentScheme>> {
        let palette = Palette::parse(base).ok_or_else(|| AppError::Validation(format!("{base:?} is not a palette")))?;
        let background = color::to_rgb(palette.bg);
        Ok(self.accent(manga_id).map(|accent| {
            let scheme = accent_scheme(accent, background);
            let [surface_1, surface_2, surface_3] =
                tinted_surfaces(palette, color::to_lab(scheme.primary)).map(|s| to_hex(color::to_rgb(s)));
            CoverAccentScheme {
                primary: to_hex(scheme.primary),
                on_primary: to_hex(scheme.on_primary),
                primary_container: to_hex(scheme.primary_container),
                on_primary_container: to_hex(scheme.on_primary_container),
                surface_1,
                surface_2,
                surface_3,
            }
        }))
    }

    pub async fn record(&self, manga: MangaCover) -> AppResult<()> {
        self.lock().requested.insert(manga.id);
        if self.sample_cached(manga).await? {
            self.persist().await;
        }
        Ok(())
    }

    async fn sample_cached(&self, manga: MangaCover) -> AppResult<bool> {
        if manga.thumbnail_url.as_deref().is_none_or(str::is_empty) || self.is_current(&manga) {
            return Ok(false);
        }
        let Some(file) = (self.cached_cover)(&manga) else {
            return Ok(false);
        };
        self.waiting().wait(file.clone(), manga.clone());
        let (id, path) = (manga.id, file.clone());
        let sample = blocking_result(move || sample_file(&path, id)).await;
        if !matches!(sample, Ok(CoverSample::NotCached)) {
            self.waiting().done(id, &file);
        }
        match sample? {
            CoverSample::NotCached => Ok(false),
            CoverSample::Sampled(rgb) => {
                self.put(&manga, rgb);
                Ok(true)
            }
        }
    }

    fn put(&self, manga: &MangaCover, rgb: Option<[u8; 3]>) {
        let accent = CachedAccent { cover_hash: cover_hash(manga), argb: rgb.map(argb_of) };
        let before = self.lock().accents.insert(manga.id, accent);
        if before.map(|b| b.argb) != Some(accent.argb) {
            self.events.publish(CoverAccentsChanged { ids: vec![manga.id] });
        }
    }

    async fn persist(&self) {
        let _saving = self.saving.lock().await;
        let text = {
            let Kept { accents, requested } = &mut *self.lock();
            if accents.len() > KEPT_ACCENTS {
                accents.retain(|id, _| requested.contains(id));
            }
            CoverAccentFile::encode(&*accents)
        };
        let file = Arc::clone(&self.file);
        if let Err(err) = blocking_result(move || file.write(&text)).await {
            tracing::warn!("Cover accents not saved: {err}");
        }
    }

    async fn sample_loop(&self, mut requests: mpsc::UnboundedReceiver<Request>) {
        while let Some(request) = requests.recv().await {
            let batch = match request {
                Request::Precache(batch) => batch,
                Request::Cached(manga) => vec![manga],
            };
            let mut changed = false;
            for manga in batch {
                let id = manga.id;
                match self.sample_cached(manga).await {
                    Ok(true) => {
                        changed = true;
                        tokio::time::sleep(SAMPLE_PAUSE).await;
                    }
                    Ok(false) => {}
                    Err(err) => tracing::warn!("Cached cover of {id} not decoded: {err}"),
                }
            }
            if changed {
                self.persist().await;
            }
        }
    }
}

fn sample_file(path: &Path, id: i64) -> AppResult<CoverSample> {
    let bytes = match std::fs::read(path) {
        Ok(bytes) => bytes,
        Err(err) if err.kind() == std::io::ErrorKind::NotFound => return Ok(CoverSample::NotCached),
        Err(err) => return Err(err.into()),
    };
    let started = Instant::now();
    let color = sample_cover(&bytes)?;
    tracing::debug!("Cover accent of {id}: sampled in {:?}", started.elapsed());
    Ok(CoverSample::Sampled(color))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::theme::{Scheme, ThemePreset};

    const ACCENT_FILE: &str = "cover_accents";

    fn cover(id: i64, url: Option<&str>, fetched: i64) -> MangaCover {
        MangaCover { id, thumbnail_url: url.map(str::to_owned), thumbnail_url_last_fetched: fetched }
    }

    #[test]
    fn cover_hash_is_javas_string_hash_of_the_cover_key() {
        assert_eq!(java_string_hash(""), 0);
        assert_eq!(java_string_hash("a"), 97);
        assert_eq!(java_string_hash("hello"), 99_162_322);
        assert_eq!(java_string_hash("polygenelubricants"), i32::MIN);
        assert_eq!(java_string_hash("文庫"), 0x6587 * 31 + 0x5eab);
        assert_eq!(java_string_hash("😀"), 0xd83d * 31 + 0xde00);
        let c = cover(3, Some("/api/v1/manga/3/thumbnail"), 1_700_000_000);
        assert_eq!(manga_cover_key(&c), "3-/api/v1/manga/3/thumbnail-1700000000");
        assert_eq!(manga_cover_key(&cover(4, None, 0)), "4-null-0");
        assert_eq!(cover_hash(&c), java_string_hash("3-/api/v1/manga/3/thumbnail-1700000000"));
    }

    #[test]
    fn sample_size_matches_android() {
        assert_eq!(sample_size_for(100, 120, 64), 1);
        assert_eq!(sample_size_for(128, 100, 64), 2);
        assert_eq!(sample_size_for(300, 450, 64), 4);
        assert_eq!(sample_size_for(100, 2_000_000, 64), 16_384);
        assert_eq!(sample_size_for(0, 0, 64), 1);
        assert_eq!(sample_size_for(u32::MAX, 1, 1), 1 << 30);
    }

    fn png(width: u32, height: u32, pixel: impl Fn(u32, u32) -> [u8; 4]) -> Vec<u8> {
        let image = image::RgbaImage::from_fn(width, height, |x, y| image::Rgba(pixel(x, y)));
        let mut bytes = std::io::Cursor::new(Vec::new());
        image.write_to(&mut bytes, image::ImageFormat::Png).unwrap();
        bytes.into_inner()
    }

    #[test]
    fn covers_are_sampled_from_their_bytes() {
        let red = png(300, 450, |_, _| [198, 40, 40, 255]);
        assert_eq!(sample_cover(&red).unwrap(), Some([198, 40, 40]));
        let split = png(400, 600, |_, y| if y < 400 { [30, 136, 229, 255] } else { [253, 216, 53, 255] });
        assert_eq!(sample_cover(&split).unwrap(), Some([30, 136, 229]));
        let grey = png(200, 300, |x, _| [x as u8, x as u8, x as u8, 255]);
        assert_eq!(sample_cover(&grey).unwrap(), None);
        assert!(sample_cover(b"not an image").is_err());
        let side = u32::try_from(MAX_TEXTURE_SIDE).unwrap();
        assert!(sample_cover(&png(side + 1, 1, |_, _| [198, 40, 40, 255])).is_err());
        for (w, h) in [(400, 600), (1200, 1800)] {
            let started = Instant::now();
            let cover = png(w, h, |x, y| [(x % 256) as u8, (y % 256) as u8, 128, 255]);
            let encoded = started.elapsed();
            let started = Instant::now();
            let image = image::load_from_memory(&cover).unwrap().to_rgba8();
            let decoded = started.elapsed();
            let started = Instant::now();
            dominant_color_of(image);
            eprintln!("{w}x{h} png: encoded in {encoded:?}, decoded in {decoded:?}, sampled in {:?}", started.elapsed());
        }
    }

    #[test]
    fn colours_round_trip_through_argb() {
        assert_eq!(argb_of([0x81, 0x76, 0x17]), 0xff81_7617);
        assert_eq!(rgb_of(0xff81_7617), [0x81, 0x76, 0x17]);
    }

    #[test]
    fn a_later_cover_of_a_waiting_title_replaces_the_earlier_one() {
        let mut waiting = Waiting::default();
        waiting.wait(PathBuf::from("a"), cover(1, Some("/a"), 1));
        waiting.wait(PathBuf::from("b1"), cover(2, Some("/b"), 1));
        waiting.wait(PathBuf::from("b2"), cover(2, Some("/b"), 2));
        assert!(waiting.take(Path::new("b1")).is_none());
        waiting.done(2, Path::new("b1"));
        assert_eq!(waiting.take(Path::new("b2")).map(|m| m.thumbnail_url_last_fetched), Some(2));
        waiting.done(1, Path::new("a"));
        assert!(waiting.take(Path::new("a")).is_none());
        assert!(waiting.by_file.is_empty() && waiting.file_of.is_empty());
    }

    fn located(dir: &Path, manga: &MangaCover) -> PathBuf {
        dir.join(format!("{}-{}", manga.id, manga.thumbnail_url_last_fetched))
    }

    fn service(dir: &Path) -> CoverAccents {
        let images = dir.to_path_buf();
        CoverAccents::new(dir.join(ACCENT_FILE), Box::new(move |m| Some(located(&images, m))), Arc::new(Hub::default()))
    }

    #[tokio::test]
    async fn recording_samples_the_cached_cover_once_and_resamples_a_changed_one() {
        let dir = crate::core::files::TestDir::new("cover-accents");
        let accents = service(&dir);
        let mut manga = cover(3, Some("/api/v1/manga/3/thumbnail"), 10);
        let write = |m: &MangaCover, bytes: &[u8]| std::fs::write(located(&dir, m), bytes).unwrap();
        accents.record(manga.clone()).await.unwrap();
        assert_eq!(accents.accent(3), None);
        assert!(!accents.is_current(&manga));
        write(&manga, &png(100, 150, |_, _| [198, 40, 40, 255]));
        accents.record(manga.clone()).await.unwrap();
        assert_eq!(accents.accent(3), Some([198, 40, 40]));
        assert!(accents.is_current(&manga));
        manga.thumbnail_url_last_fetched = 11;
        assert!(!accents.is_current(&manga));
        write(&manga, &png(100, 150, |_, _| [30, 136, 229, 255]));
        accents.record(manga.clone()).await.unwrap();
        assert_eq!(accents.accent(3), Some([30, 136, 229]));
        let grey = cover(4, Some("/api/v1/manga/4/thumbnail"), 1);
        write(&grey, &png(64, 64, |_, _| [128, 128, 128, 255]));
        accents.record(grey.clone()).await.unwrap();
        assert!(accents.is_current(&grey));
        assert_eq!(accents.accent(4), None);
        let light = ThemePreset::Default.base(Scheme::Light);
        assert_eq!(accents.scheme(4, ThemePreset::Default.base(Scheme::Dark)).unwrap(), None);
        let scheme = accents.scheme(3, light).unwrap().unwrap();
        assert!(scheme.primary.starts_with('#') && scheme.on_primary == "#ffffff");
        assert!(scheme.surface_1.starts_with('#') && scheme.surface_1 != scheme.surface_3);
        assert!(accents.scheme(3, ["nope", light[1], light[2], light[3]]).is_err());
        let text = std::fs::read_to_string(dir.join(ACCENT_FILE)).unwrap();
        let reloaded: BTreeMap<i64, CachedAccent> = CoverAccentFile::new(dir.join(ACCENT_FILE)).load().unwrap();
        assert_eq!(reloaded[&3].argb, Some(0xff1e_88e5), "{text}");
        assert_eq!(reloaded[&4].argb, None);
    }

    async fn eventually(done: impl Fn() -> bool) {
        for _ in 0..400 {
            if done() {
                return;
            }
            tokio::time::sleep(Duration::from_millis(5)).await;
        }
    }

    #[tokio::test]
    async fn a_waiting_cover_is_sampled_once_the_image_cache_writes_it() {
        let dir = crate::core::files::TestDir::new("cover-accents-wait");
        let accents = Arc::new(service(&dir));
        let receiver = accents.receiver.claim().unwrap();
        let looping = tokio::spawn({
            let accents = Arc::clone(&accents);
            async move { accents.sample_loop(receiver).await }
        });
        let manga = cover(5, Some("/api/v1/manga/5/thumbnail"), 1);
        accents.precache(vec![manga.clone()]);
        eventually(|| !accents.waiting().by_file.is_empty()).await;
        assert_eq!(accents.accent(5), None);
        accents.cover_cached(&dir.join("elsewhere"));
        let file = located(&dir, &manga);
        std::fs::write(&file, png(60, 90, |_, _| [198, 40, 40, 255])).unwrap();
        accents.cover_cached(&file);
        eventually(|| accents.accent(5).is_some()).await;
        assert_eq!(accents.accent(5), Some([198, 40, 40]));
        assert!(accents.waiting().by_file.is_empty());
        looping.abort();
    }

    #[tokio::test]
    async fn past_the_cap_only_the_titles_asked_for_this_session_are_kept() {
        let dir = crate::core::files::TestDir::new("cover-accents-prune");
        let accents = service(&dir);
        let count = i64::try_from(KEPT_ACCENTS).unwrap();
        accents.lock().accents.extend((0..count).map(|id| (id, CachedAccent { cover_hash: 1, argb: None })));
        accents.lock().requested.extend([3, 7]);
        accents.persist().await;
        assert_eq!(accents.lock().accents.len(), KEPT_ACCENTS);
        accents.lock().accents.insert(count, CachedAccent { cover_hash: 1, argb: None });
        accents.persist().await;
        assert_eq!(accents.lock().accents.keys().copied().collect::<Vec<_>>(), vec![3, 7]);
        let reloaded: BTreeMap<i64, CachedAccent> = CoverAccentFile::new(dir.join(ACCENT_FILE)).load().unwrap();
        assert_eq!(reloaded.len(), 2);
    }
}
