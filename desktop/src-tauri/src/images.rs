use std::collections::{HashMap, VecDeque};
use std::fs;
use std::future::Future;
use std::num::NonZero;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, PoisonError};
use std::time::{Duration, SystemTime};

use bytes::Bytes;
use futures_util::future::{BoxFuture, FutureExt, Shared, WeakShared};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tauri::http::{header, Request, Response, StatusCode};
use tauri::{AppHandle, Manager, UriSchemeResponder};
use tokio::sync::oneshot;

use crate::core::budget::{prune_target, CacheLimits, MAX_IMAGE_BYTES};
use crate::core::blocking::blocking;
use crate::core::files::write_disposable;
use crate::core::gate::NewestFirst;
use crate::core::image_kind::ImageKind;
use crate::core::resample::{self, Encoding, Shape};
use crate::core::time::{DAY, HOUR};
use crate::domain::offline::offline_chapter_store::OfflineChapterStore;
use crate::domain::server::bounded_read::read_bytes_capped;
use crate::domain::server::http_client::Call;
use crate::domain::server::model::server_url_preference::origin_label;
use crate::domain::server::public_address;
use crate::error::{AppError, AppResult};
use crate::state::MAX_READER_THREADS;
use crate::ManagedServices;

pub const SCHEME: &str = "img";
pub const FRESH: &str = "fresh";
pub const BOX: &str = "box";
pub const FIT: &str = "fit";
const OFFLINE_PREFIX: &str = "offline";
pub const EXTERNAL_PATH: &str = "/external";
pub const CONNECTION_HEADER: &str = "x-bunko-connection";

const SERVER_FETCHES: usize = MAX_READER_THREADS as usize;
const DECODES: usize = 4;
const TOUCH_AFTER: Duration = HOUR;
const PAGE_LIST_LIFE: Duration = DAY;
const EXTERNAL_ORIGIN: &str = "external";
const SCALED_ORIGIN: &str = "scaled";
const SCALED_GENERATION: u32 = 1;

type Fetched = Result<Bytes, Arc<AppError>>;
type Fetch = BoxFuture<'static, Fetched>;
type Download = BoxFuture<'static, AppResult<Vec<u8>>>;
type Key = (PathBuf, Option<Shape>);
type Waiting = VecDeque<(u64, oneshot::Sender<()>)>;
type OnWritten = Box<dyn Fn(&Path) + Send + Sync>;

pub struct Images {
    covers: Arc<ImageCache>,
    pages: Arc<ImageCache>,
    gate: Arc<NewestFirst>,
    decodes: Arc<NewestFirst>,
    flights: Mutex<HashMap<PathBuf, WeakShared<Fetch>>>,
    tickets: Arc<Tickets>,
}

#[derive(Serialize, Deserialize)]
struct PageList {
    kept_at: SystemTime,
    urls: Vec<String>,
}

impl PageList {
    fn is_fresh(&self, now: SystemTime) -> bool {
        !self.urls.is_empty() && now.duration_since(self.kept_at).is_ok_and(|age| age <= PAGE_LIST_LIFE)
    }
}

enum Source {
    Offline(PathBuf),
    Server { resource: String, cache: Arc<ImageCache>, file: PathBuf, fresh: bool, versioned: bool },
    External { url: url::Url, file: PathBuf },
}

struct Wanted {
    source: Source,
    shape: Option<Shape>,
    page: bool,
}

impl Wanted {
    fn key(&self) -> Option<Key> {
        match (&self.source, self.shape) {
            (Source::Offline(_), None) => None,
            (Source::Offline(file) | Source::Server { file, .. } | Source::External { file, .. }, shape) => Some((file.clone(), shape)),
        }
    }
}

trait Originals {
    fn saved(&self) -> &OfflineChapterStore;
    fn server_url(&self) -> Option<url::Url>;
    fn server_image(&self, resource: &str) -> Download;
    fn web_image(&self, url: url::Url) -> Download;
}

impl Originals for ManagedServices {
    fn saved(&self) -> &OfflineChapterStore {
        &self.domain.offline_chapters.store
    }

    fn server_url(&self) -> Option<url::Url> {
        self.data.http.server_url()
    }

    fn server_image(&self, resource: &str) -> Download {
        let http = Arc::clone(&self.data.http);
        let call = Call::get(resource.trim_start_matches('/'));
        async move { read_bytes_capped(http.send(&call).await?, MAX_IMAGE_BYTES).await }.boxed()
    }

    fn web_image(&self, url: url::Url) -> Download {
        let external = Arc::clone(&self.data.external_http);
        async move {
            let response = external.client()?.get(url).send().await?.error_for_status()?;
            read_bytes_capped(response, MAX_IMAGE_BYTES).await
        }
        .boxed()
    }
}

pub fn handle(app: &AppHandle, request: Request<Vec<u8>>, responder: UriSchemeResponder) {
    let Some(services) = app.try_state::<ManagedServices>() else {
        responder.respond(failed(&AppError::Platform("The app is still starting".to_owned())));
        return;
    };
    let path = request.uri().path().to_owned();
    let wanted = services.images.wanted(services.inner(), &path, request.uri().query());
    let ticket = services.images.ticket(&wanted);
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
        let services = app.state::<ManagedServices>();
        responder.respond(services.images.answer(services.inner(), &path, wanted, ticket).await);
    });
}

pub(crate) async fn read_image(services: &ManagedServices, path: &str, query: Option<&str>) -> AppResult<Bytes> {
    let wanted = services.images.wanted(services, path, query)?;
    services.images.original(services, wanted.source).await
}

pub(crate) fn cancel_image(services: &ManagedServices, address: &str) {
    services.images.cancel(services, address);
}

impl Images {
    pub fn new(images_dir: PathBuf, chapters_dir: PathBuf, limits: CacheLimits, on_cover_written: OnWritten) -> Self {
        Self {
            covers: ImageCache::new(images_dir, limits.images, Some(on_cover_written)),
            pages: ImageCache::new(chapters_dir, limits.chapters, None),
            gate: NewestFirst::new(SERVER_FETCHES),
            decodes: NewestFirst::new(std::thread::available_parallelism().map_or(1, NonZero::get).min(DECODES)),
            flights: Mutex::default(),
            tickets: Arc::default(),
        }
    }

    pub async fn chapter_pages(
        &self,
        server_url: Option<&url::Url>,
        chapter_id: i64,
        ask: impl Future<Output = AppResult<Vec<String>>>,
    ) -> AppResult<Vec<String>> {
        let Some(server_url) = server_url else {
            return ask.await;
        };
        let list = self.pages.file(&origin_label(server_url), &format!("pages/{chapter_id}"));
        let kept = self.pages.read(&list).await.and_then(|bytes| serde_json::from_slice::<PageList>(&bytes).ok());
        if let Some(kept) = kept.as_ref().filter(|kept| kept.is_fresh(SystemTime::now())) {
            let files: Vec<PathBuf> = kept.urls.iter().map(|url| cached_page(&self.pages.dir, server_url, url)).collect();
            if blocking(move || files.iter().all(|file| fs::metadata(file).is_ok_and(|meta| meta.len() > 0))).await? {
                return Ok(kept.urls.clone());
            }
        }
        match ask.await {
            Ok(urls) => {
                let kept = PageList { kept_at: SystemTime::now(), urls };
                if let Some(bytes) = serde_json::to_vec(&kept).ok().filter(|_| !kept.urls.is_empty()) {
                    self.pages.put(list, Bytes::from(bytes));
                }
                Ok(kept.urls)
            }
            Err(err) => kept.map(|kept| kept.urls).ok_or(err),
        }
    }

    pub fn set_limits(&self, limits: CacheLimits) {
        self.covers.set_budget(limits.images);
        self.pages.set_budget(limits.chapters);
    }

    pub fn start(&self) {
        self.covers.prune();
        self.pages.prune();
    }

    fn ticket(&self, wanted: &AppResult<Wanted>) -> Option<Ticket> {
        wanted.as_ref().ok().and_then(Wanted::key).map(|key| self.tickets.issue(key))
    }

    fn cancel(&self, originals: &impl Originals, address: &str) -> bool {
        url::Url::parse(address)
            .ok()
            .and_then(|url| self.wanted(originals, url.path(), url.query()).ok()?.key())
            .is_some_and(|key| self.tickets.cancel_oldest(&key))
    }

    async fn answer(&self, originals: &impl Originals, path: &str, wanted: AppResult<Wanted>, ticket: Option<Ticket>) -> Response<Vec<u8>> {
        let read = async { self.load(originals, wanted?).await };
        let read = match ticket {
            Some(mut ticket) => tokio::select! {
                read = read => read,
                () = ticket.cancelled() => return failed(&AppError::Platform("Cancelled".to_owned())),
            },
            None => read.await,
        };
        match read {
            Ok(bytes) => ok(bytes),
            Err(err) => {
                tracing::debug!("Image {path} failed: {err}");
                failed(&err)
            }
        }
    }

    fn wanted(&self, originals: &impl Originals, path: &str, query: Option<&str>) -> AppResult<Wanted> {
        let (shape, query) = without_shape(query.unwrap_or_default())?;
        Ok(Wanted { source: self.source(originals, path, &query)?, shape, page: is_chapter_page(path) || is_saved_page(path) })
    }

    fn source(&self, originals: &impl Originals, path: &str, query: &str) -> AppResult<Source> {
        if path == EXTERNAL_PATH {
            let url = external_url(Some(query)).ok_or_else(|| AppError::Validation("Not an image address".to_owned()))?;
            let file = self.covers.file(EXTERNAL_ORIGIN, url.as_str());
            return Ok(Source::External { url, file });
        }
        if let Some(offline) = offline_file(originals.saved(), path) {
            return offline.map(Source::Offline);
        }
        if !path.starts_with("/api/") {
            return Err(AppError::Validation(format!("{path} is not a server image")));
        }
        let server_url = originals.server_url().ok_or_else(|| AppError::Validation("No server address is set".to_owned()))?;
        let (fresh, query) = without_fresh(query);
        let resource = resource_of(path, &query);
        let page = is_chapter_page(path);
        let versioned = page || query.split('&').any(|kv| kv.starts_with("v="));
        let cache = if page { &self.pages } else { &self.covers };
        let file = cache.file(&origin_label(&server_url), &resource);
        Ok(Source::Server { resource, cache: Arc::clone(cache), file, fresh: page && fresh, versioned })
    }

    async fn load(&self, originals: &impl Originals, wanted: Wanted) -> AppResult<Bytes> {
        let original = self.original(originals, wanted.source).await?;
        Ok(match wanted.shape {
            Some(shape) if wanted.page => self.scale(original, shape, Encoding::Quick, None).await,
            Some(shape) => self.scaled_cover(original, shape).await,
            None => original,
        })
    }

    async fn scaled_cover(&self, original: Bytes, shape: Shape) -> Bytes {
        let (covers, bytes) = (Arc::clone(&self.covers), original.clone());
        let found = blocking(move || {
            let file = covers.scaled_file(&bytes, shape);
            (read_touching(&file), file)
        });
        match found.await {
            Ok((Some(kept), _)) => Bytes::from(kept),
            Ok((None, file)) => self.scale(original, shape, Encoding::Compact, Some(file)).await,
            Err(_) => original,
        }
    }

    async fn scale(&self, original: Bytes, shape: Shape, encoding: Encoding, file: Option<PathBuf>) -> Bytes {
        let pass = self.decodes.enter().await;
        let (covers, bytes) = (Arc::clone(&self.covers), original.clone());
        let made = blocking(move || {
            let _pass = pass;
            if let Some(kept) = file.as_deref().and_then(read_touching) {
                return Some(kept);
            }
            let made = resample::render(&bytes, shape, encoding).unwrap_or_else(|err| {
                tracing::debug!("Could not scale an image: {err}");
                None
            })?;
            if let Some(file) = &file {
                covers.keep(file, &made);
            }
            Some(made)
        });
        made.await.ok().flatten().map_or(original, Bytes::from)
    }

    async fn original(&self, originals: &impl Originals, source: Source) -> AppResult<Bytes> {
        match source {
            Source::Offline(file) => match tokio::fs::read(&file).await {
                Ok(bytes) => Ok(Bytes::from(bytes)),
                Err(_) => Err(AppError::NotFound(file.display().to_string())),
            },
            Source::External { url, file } => {
                if let Some(bytes) = self.covers.read(&file).await {
                    return Ok(bytes);
                }
                self.fly(&file, &self.covers, originals.web_image(url)).await
            }
            Source::Server { resource, cache, file, fresh, versioned } => {
                if versioned && !fresh {
                    if let Some(bytes) = cache.read(&file).await {
                        return Ok(bytes);
                    }
                }
                let gate = Arc::clone(&self.gate);
                let download = originals.server_image(&resource);
                let fetch = async move {
                    let _pass = gate.enter().await;
                    download.await
                };
                match self.fly(&file, &cache, fetch).await {
                    Err(err) if err.is_network() && !fresh => cache.read(&file).await.ok_or(err),
                    fetched => fetched,
                }
            }
        }
    }

    async fn fly<F>(&self, file: &Path, cache: &Arc<ImageCache>, fetch: F) -> AppResult<Bytes>
    where
        F: Future<Output = AppResult<Vec<u8>>> + Send + 'static,
    {
        let flight = {
            let mut flights = self.flights.lock().unwrap_or_else(PoisonError::into_inner);
            match flights.get(file).and_then(WeakShared::upgrade) {
                Some(flight) => flight,
                None => {
                    let cache = Arc::clone(cache);
                    let target = file.to_owned();
                    let flight: Shared<Fetch> = async move {
                        let bytes = Bytes::from(fetch.await.map_err(Arc::new)?);
                        cache.put(target, bytes.clone());
                        Ok(bytes)
                    }
                    .boxed()
                    .shared();
                    flights.retain(|_, weak| weak.upgrade().is_some());
                    if let Some(weak) = flight.downgrade() {
                        flights.insert(file.to_owned(), weak);
                    }
                    flight
                }
            }
        };
        flight.await.map_err(|err| Arc::try_unwrap(err).unwrap_or_else(|shared| shared.copied()))
    }
}

#[derive(Default)]
struct Tickets {
    next: AtomicU64,
    open: Mutex<HashMap<Key, Waiting>>,
}

struct Ticket {
    tickets: Arc<Tickets>,
    key: Key,
    id: u64,
    cancelled: oneshot::Receiver<()>,
}

impl Tickets {
    fn issue(self: &Arc<Self>, key: Key) -> Ticket {
        let id = self.next.fetch_add(1, Ordering::Relaxed);
        let (tx, rx) = oneshot::channel();
        self.open.lock().unwrap_or_else(PoisonError::into_inner).entry(key.clone()).or_default().push_back((id, tx));
        Ticket { tickets: Arc::clone(self), key, id, cancelled: rx }
    }

    fn cancel_oldest(&self, key: &Key) -> bool {
        let mut open = self.open.lock().unwrap_or_else(PoisonError::into_inner);
        let Some(waiting) = open.get_mut(key) else {
            return false;
        };
        let oldest = waiting.pop_front();
        if waiting.is_empty() {
            open.remove(key);
        }
        oldest.is_some_and(|(_, tx)| tx.send(()).is_ok())
    }
}

impl Ticket {
    async fn cancelled(&mut self) {
        if (&mut self.cancelled).await.is_err() {
            std::future::pending::<()>().await;
        }
    }
}

impl Drop for Ticket {
    fn drop(&mut self) {
        let mut open = self.tickets.open.lock().unwrap_or_else(PoisonError::into_inner);
        if let Some(waiting) = open.get_mut(&self.key) {
            waiting.retain(|(id, _)| *id != self.id);
            if waiting.is_empty() {
                open.remove(&self.key);
            }
        }
    }
}

struct ImageCache {
    dir: PathBuf,
    budget: AtomicU64,
    held: AtomicU64,
    pruning: AtomicBool,
    on_written: Option<OnWritten>,
}

impl ImageCache {
    fn new(dir: PathBuf, budget: u64, on_written: Option<OnWritten>) -> Arc<Self> {
        Arc::new(Self { dir, budget: AtomicU64::new(budget), held: AtomicU64::new(0), pruning: AtomicBool::new(false), on_written })
    }

    fn file(&self, origin: &str, resource: &str) -> PathBuf {
        cache_file(&self.dir, origin, resource)
    }

    async fn read(&self, file: &Path) -> Option<Bytes> {
        let file = file.to_owned();
        blocking(move || read_touching(&file)).await.ok().flatten().map(Bytes::from)
    }

    fn scaled_file(&self, original: &[u8], shape: Shape) -> PathBuf {
        self.file(SCALED_ORIGIN, &format!("{SCALED_GENERATION} {} {shape}", hex::encode(Sha256::digest(original))))
    }

    fn put(self: &Arc<Self>, file: PathBuf, bytes: Bytes) {
        let cache = Arc::clone(self);
        tauri::async_runtime::spawn_blocking(move || {
            if !write(&file, &bytes) {
                return;
            }
            if let Some(on_written) = &cache.on_written {
                on_written(&file);
            }
            if cache.outgrows(bytes.len()) {
                cache.prune_now();
            }
        });
    }

    fn keep(self: &Arc<Self>, file: &Path, bytes: &[u8]) {
        if write(file, bytes) && self.outgrows(bytes.len()) {
            self.prune();
        }
    }

    fn outgrows(&self, written: usize) -> bool {
        let written = written as u64;
        self.held.fetch_add(written, Ordering::Relaxed) + written > self.budget.load(Ordering::Relaxed)
    }

    fn set_budget(self: &Arc<Self>, budget: u64) {
        if self.budget.swap(budget, Ordering::SeqCst) != budget {
            self.prune();
        }
    }

    fn prune(self: &Arc<Self>) {
        let cache = Arc::clone(self);
        tauri::async_runtime::spawn_blocking(move || cache.prune_now());
    }

    fn prune_now(&self) {
        loop {
            if self.pruning.swap(true, Ordering::SeqCst) {
                return;
            }
            let budget = self.budget.load(Ordering::SeqCst);
            let before = self.held.load(Ordering::Relaxed);
            let left = prune(&self.dir, budget);
            self.held.fetch_add(left.wrapping_sub(before), Ordering::Relaxed);
            self.pruning.store(false, Ordering::SeqCst);
            if self.budget.load(Ordering::SeqCst) == budget {
                return;
            }
        }
    }
}

fn write(file: &Path, bytes: &[u8]) -> bool {
    write_disposable(file, bytes).inspect_err(|err| tracing::debug!("Could not cache an image: {err}")).is_ok()
}

fn read_touching(file: &Path) -> Option<Vec<u8>> {
    let bytes = fs::read(file).ok().filter(|bytes| !bytes.is_empty())?;
    let stale = fs::metadata(file)
        .and_then(|meta| meta.modified())
        .is_ok_and(|modified| modified.elapsed().is_ok_and(|age| age >= TOUCH_AFTER));
    if stale {
        if let Ok(handle) = fs::OpenOptions::new().write(true).open(file) {
            let _ = handle.set_modified(SystemTime::now());
        }
    }
    Some(bytes)
}

fn prune(cache: &Path, budget: u64) -> u64 {
    let mut files: Vec<(SystemTime, u64, PathBuf)> = cache_files(cache)
        .filter_map(|f| {
            let meta = f.metadata().ok()?;
            Some((meta.modified().ok()?, meta.len(), f.path()))
        })
        .collect();
    let mut total: u64 = files.iter().map(|f| f.1).sum();
    if total <= budget {
        return total;
    }
    files.sort_by_key(|f| f.0);
    for (_, len, path) in files {
        if total <= prune_target(budget) {
            break;
        }
        if fs::remove_file(&path).is_ok() {
            total -= len;
        }
    }
    total
}

pub fn cached_page(chapters_dir: &Path, server_url: &url::Url, url: &str) -> PathBuf {
    let (path, query) = url.split_once('?').unwrap_or((url, ""));
    let (_, query) = without_fresh(query);
    cache_file(chapters_dir, &origin_label(server_url), &resource_of(path, &query))
}

fn resource_of(path: &str, query: &str) -> String {
    if query.is_empty() { path.to_owned() } else { format!("{path}?{query}") }
}

fn external_url(query: Option<&str>) -> Option<url::Url> {
    let raw = url::form_urlencoded::parse(query?.as_bytes()).find(|(k, _)| k == "u").map(|(_, v)| v.into_owned())?;
    url::Url::parse(&raw).ok().filter(public_address::is_public_url)
}

pub fn offline_page_path(manga_id: i64, chapter_id: i64, index: i32) -> String {
    format!("/{OFFLINE_PREFIX}/{manga_id}/{chapter_id}/{index}")
}

pub fn offline_cover_path(manga_id: i64) -> String {
    format!("/{OFFLINE_PREFIX}/{manga_id}/cover")
}

fn digits(segment: &str) -> Option<i64> {
    Some(segment).filter(|s| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit())).and_then(|s| s.parse().ok())
}

fn segments(path: &str) -> Vec<&str> {
    path.trim_matches('/').split('/').collect()
}

fn offline_file(store: &OfflineChapterStore, path: &str) -> Option<AppResult<PathBuf>> {
    let found = match segments(path).as_slice() {
        [OFFLINE_PREFIX, m, "cover"] => digits(m).map(|m| store.cover_path(m)),
        [OFFLINE_PREFIX, m, c, p] => match (digits(m), digits(c), digits(p).and_then(|p| i32::try_from(p).ok())) {
            (Some(m), Some(c), Some(p)) => Some(store.page_path(m, c, p)),
            _ => None,
        },
        [OFFLINE_PREFIX, ..] => Some(None),
        _ => return None,
    };
    Some(found.flatten().ok_or_else(|| AppError::NotFound(path.to_owned())))
}

fn is_chapter_page(path: &str) -> bool {
    matches!(segments(path).as_slice(), ["api", "v1", "manga", m, "chapter", c, "page", p]
        if digits(m).is_some() && digits(c).is_some() && digits(p).is_some())
}

fn is_saved_page(path: &str) -> bool {
    matches!(segments(path).as_slice(), [OFFLINE_PREFIX, _, _, _])
}

fn without_shape(query: &str) -> AppResult<(Option<Shape>, String)> {
    let (mut boxes, mut fits, mut rest) = (Vec::new(), Vec::new(), Vec::new());
    for kv in query.split('&') {
        match kv.split_once('=').unwrap_or((kv, "")) {
            (BOX, size) => boxes.push(size),
            (FIT, fit) => fits.push(fit),
            _ => rest.push(kv),
        }
    }
    let shape = match (boxes.as_slice(), fits.as_slice()) {
        ([], _) => return Ok((None, query.to_owned())),
        ([size], [fit]) => Shape::parse(size, fit),
        _ => None,
    };
    let shape = shape.ok_or_else(|| AppError::Validation("Not a size to scale an image to".to_owned()))?;
    Ok((Some(shape), rest.join("&")))
}

fn without_fresh(query: &str) -> (bool, String) {
    let fresh = query.split('&').any(|kv| kv == FRESH);
    (fresh, query.split('&').filter(|kv| *kv != FRESH && !kv.is_empty()).collect::<Vec<_>>().join("&"))
}

fn cover_resource(thumbnail_url: &str, last_fetched: i64) -> String {
    let versioned = if last_fetched > 0 {
        format!("{thumbnail_url}{}v={last_fetched}", if thumbnail_url.contains('?') { '&' } else { '?' })
    } else {
        thumbnail_url.to_owned()
    };
    let lower = versioned.to_ascii_lowercase();
    let rel = if lower.starts_with("http://") || lower.starts_with("https://") {
        match url::Url::parse(&versioned) {
            Ok(url) => match url.query() {
                Some(q) => format!("{}?{q}", url.path()),
                None => url.path().to_owned(),
            },
            Err(_) => return String::new(),
        }
    } else {
        versioned
    };
    let rel = if rel.starts_with('/') { rel } else { format!("/{rel}") };
    match rel.split_once('?') {
        Some((path, query)) => match without_fresh(query) {
            (_, query) if query.is_empty() => path.to_owned(),
            (_, query) => format!("{path}?{query}"),
        },
        None => rel,
    }
}

pub fn cached_cover(images_dir: &Path, server_url: &url::Url, thumbnail_url: &str, last_fetched: i64) -> PathBuf {
    cache_file(images_dir, &origin_label(server_url), &cover_resource(thumbnail_url, last_fetched))
}

fn cache_file(cache: &Path, origin: &str, resource: &str) -> PathBuf {
    let digest = hex::encode(Sha256::digest(format!("{origin}\n{resource}")));
    cache.join(&digest[..2]).join(&digest[2..])
}

fn ok(bytes: Bytes) -> Response<Vec<u8>> {
    Response::builder()
        .status(StatusCode::OK)
        .header(header::CONTENT_TYPE, ImageKind::mime_of(&bytes))
        .header(header::CACHE_CONTROL, "no-store")
        .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
        .body(Vec::from(bytes))
        .unwrap_or_else(|_| Response::new(Vec::new()))
}

fn failed(err: &AppError) -> Response<Vec<u8>> {
    let status = match err {
        AppError::Validation(_) => StatusCode::BAD_REQUEST,
        AppError::NotFound(_) => StatusCode::NOT_FOUND,
        AppError::Connection { .. } => StatusCode::BAD_GATEWAY,
        _ => StatusCode::INTERNAL_SERVER_ERROR,
    };
    let mut response = Response::builder()
        .status(status)
        .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
        .header(header::ACCESS_CONTROL_EXPOSE_HEADERS, CONNECTION_HEADER);
    if let AppError::Connection { kind, .. } = err {
        response = response.header(CONNECTION_HEADER, kind.as_str());
    }
    response.body(Vec::new()).unwrap_or_else(|_| Response::new(Vec::new()))
}

fn cache_files(cache: &Path) -> impl Iterator<Item = fs::DirEntry> {
    fs::read_dir(cache)
        .into_iter()
        .flatten()
        .flatten()
        .filter_map(|dir| fs::read_dir(dir.path()).ok())
        .flatten()
        .flatten()
}

pub fn cache_size(cache: &Path) -> u64 {
    cache_files(cache).filter_map(|f| f.metadata().ok()).map(|m| m.len()).sum()
}

pub fn clear_cache(cache: &Path) {
    for file in cache_files(cache) {
        let _ = fs::remove_file(file.path());
    }
}

#[cfg(test)]
mod tests {
    use std::fs;
    use std::path::{Path, PathBuf};
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::sync::{Arc, Mutex};
    use std::time::{Duration, Instant, SystemTime};

    use bytes::Bytes;
    use futures_util::future::{join_all, FutureExt};
    use tauri::http::{header, Response, Uri};
    use tokio::sync::Semaphore;
    use tokio::task::JoinHandle;

    use super::{
        external_url, is_chapter_page, offline_file, without_fresh, without_shape, Download, ImageCache, Images, Originals, Source, Tickets,
        CONNECTION_HEADER, TOUCH_AFTER,
    };
    use crate::core::budget::CacheLimits;
    use crate::core::files::TestDir;
    use crate::core::gate::NewestFirst;
    use crate::core::resample::{self, Encoding, Shape};
    use crate::core::time::{DAY, HOUR};
    use crate::domain::offline::offline_chapter_store::OfflineChapterStore;
    use crate::domain::server::connection_error::ConnectionError;
    use crate::error::{AppError, AppResult};

    #[test]
    fn offline_paths_map_into_the_store_and_nothing_else() {
        let dir = TestDir::new("images-offline");
        let store = OfflineChapterStore::new(dir.to_path_buf());
        store.make_chapter_dir(3, 12).unwrap();
        store.write_page(3, 12, 0, b"p").unwrap();
        assert!(offline_file(&store, "/offline/3/12/0").unwrap().is_ok());
        assert!(offline_file(&store, "/offline/3/12/1").unwrap().is_err());
        assert!(offline_file(&store, "/offline/3/cover").unwrap().is_err());
        assert!(offline_file(&store, "/offline/../12/0").unwrap().is_err());
        assert!(offline_file(&store, "/offline/3/12/0/x").unwrap().is_err());
        assert!(offline_file(&store, "/offline/3/12/99999999999").unwrap().is_err());
        assert!(offline_file(&store, "/api/v1/manga/3/thumbnail").is_none());
    }

    #[test]
    fn external_images_take_only_web_addresses() {
        assert_eq!(external_url(Some("u=https%3A%2F%2Fs4.anilist.co%2Fcover.jpg")).unwrap().as_str(), "https://s4.anilist.co/cover.jpg");
        assert!(external_url(Some("u=file%3A%2F%2F%2Fetc%2Fpasswd")).is_none());
        assert!(external_url(Some("u=not%20a%20url")).is_none());
        assert!(external_url(Some("x=https%3A%2F%2Fa.b%2Fc")).is_none());
        assert!(external_url(None).is_none());
        assert!(external_url(Some("u=http%3A%2F%2Flocalhost%3A4567%2Fapi%2Fv1%2Fsettings")).is_none());
        assert!(external_url(Some("u=http%3A%2F%2F127.0.0.1%2Fa.jpg")).is_none());
        assert!(external_url(Some("u=http%3A%2F%2F192.168.1.10%2Fa.jpg")).is_none());
        assert!(external_url(Some("u=http%3A%2F%2F%5B%3A%3A1%5D%2Fa.jpg")).is_none());
    }

    #[test]
    fn cache_size_and_clear_cover_the_two_level_layout() {
        let dir = TestDir::new("images-cache");
        fs::create_dir_all(dir.join("ab")).unwrap();
        fs::write(dir.join("ab").join("one"), b"1234").unwrap();
        fs::write(dir.join("ab").join("two"), b"56").unwrap();
        assert_eq!(super::cache_size(&dir), 6);
        super::clear_cache(&dir);
        assert_eq!(super::cache_size(&dir), 0);
        assert!(dir.join("ab").is_dir());
    }

    #[test]
    fn cover_resources_match_the_webview_cover_urls() {
        use super::cover_resource;
        assert_eq!(cover_resource("/api/v1/manga/3/thumbnail", 0), "/api/v1/manga/3/thumbnail");
        assert_eq!(cover_resource("/api/v1/manga/3/thumbnail", 1700000000), "/api/v1/manga/3/thumbnail?v=1700000000");
        assert_eq!(cover_resource("/api/v1/manga/3/thumbnail?x=1", 5), "/api/v1/manga/3/thumbnail?x=1&v=5");
        assert_eq!(cover_resource("api/v1/manga/3/thumbnail", 0), "/api/v1/manga/3/thumbnail");
        assert_eq!(cover_resource("http://host:4567/api/v1/manga/3/thumbnail", 7), "/api/v1/manga/3/thumbnail?v=7");
        assert_eq!(cover_resource("/api/v1/manga/3/thumbnail?fresh&&x=1", 0), "/api/v1/manga/3/thumbnail?x=1");
    }

    #[test]
    fn only_chapter_pages_go_to_the_chapter_cache() {
        assert!(is_chapter_page("/api/v1/manga/3/chapter/12/page/0"));
        assert!(!is_chapter_page("/api/v1/manga/3/thumbnail"));
        assert!(!is_chapter_page("/api/v1/manga/x/chapter/12/page/0"));
        assert_eq!(without_fresh("fresh"), (true, String::new()));
        assert_eq!(without_fresh("v=2&fresh&"), (true, "v=2".to_owned()));
        assert_eq!(without_fresh("freshness=1"), (false, "freshness=1".to_owned()));
    }

    fn aged(file: &Path, age: Duration) {
        fs::OpenOptions::new().write(true).open(file).unwrap().set_modified(SystemTime::now() - age).unwrap();
    }

    #[test]
    fn a_hit_touches_an_old_file_and_the_prune_drops_the_least_recently_used() {
        let dir = TestDir::new("images-prune");
        fs::create_dir_all(dir.join("ab")).unwrap();
        for (name, age) in [("old", 3), ("older", 4), ("oldest", 5)] {
            let file = dir.join("ab").join(name);
            fs::write(&file, [0u8; 10]).unwrap();
            aged(&file, TOUCH_AFTER * age);
        }
        assert_eq!(super::read_touching(&dir.join("ab").join("oldest")).unwrap().len(), 10);
        super::prune(&dir, 15);
        assert!(dir.join("ab").join("oldest").exists());
        assert!(!dir.join("ab").join("older").exists());
        assert!(!dir.join("ab").join("old").exists());

        fs::write(dir.join("ab").join("empty"), b"").unwrap();
        assert!(super::read_touching(&dir.join("ab").join("empty")).is_none());
    }

    #[test]
    fn a_cancel_reaches_the_oldest_waiter_and_a_finished_one_leaves_nothing() {
        let tickets = Arc::new(Tickets::default());
        let key = (PathBuf::from("/k"), None);
        let mut first = tickets.issue(key.clone());
        let mut second = tickets.issue(key.clone());
        assert!(tickets.cancel_oldest(&key));
        assert!(first.cancelled.try_recv().is_ok());
        assert!(second.cancelled.try_recv().is_err());
        drop(second);
        drop(first);
        assert!(tickets.open.lock().unwrap().is_empty());
        assert!(!tickets.cancel_oldest(&key));
    }

    struct Counted(Arc<AtomicUsize>);

    impl Drop for Counted {
        fn drop(&mut self) {
            self.0.fetch_add(1, Ordering::SeqCst);
        }
    }

    #[tokio::test]
    async fn waiters_share_one_fetch_and_the_last_one_leaving_drops_it() {
        let dir = TestDir::new("images-flights");
        let images = Images::new(dir.join("images"), dir.join("pages"), CacheLimits::of(300, 300), Box::new(|_| {}));
        let cache = Arc::clone(&images.covers);
        let file = cache.file("o", "/a");
        let runs = Arc::new(AtomicUsize::new(0));
        let fetch = |runs: Arc<AtomicUsize>| async move {
            runs.fetch_add(1, Ordering::SeqCst);
            tokio::time::sleep(Duration::from_millis(20)).await;
            Ok::<_, AppError>(b"img".to_vec())
        };
        let (a, b) = tokio::join!(images.fly(&file, &cache, fetch(Arc::clone(&runs))), images.fly(&file, &cache, fetch(Arc::clone(&runs))));
        assert_eq!((a.unwrap(), b.unwrap(), runs.load(Ordering::SeqCst)), (Bytes::from_static(b"img"), Bytes::from_static(b"img"), 1));

        let dropped = Arc::new(AtomicUsize::new(0));
        let guard = Counted(Arc::clone(&dropped));
        let stuck = async move {
            let _guard = guard;
            std::future::pending::<()>().await;
            Ok::<_, AppError>(Vec::new())
        };
        let other = cache.file("o", "/b");
        let waiting = images.fly(&other, &cache, stuck);
        assert!(tokio::time::timeout(Duration::from_millis(10), waiting).await.is_err());
        assert_eq!(dropped.load(Ordering::SeqCst), 1);
        assert!(images.flights.lock().unwrap().get(&other).and_then(|weak| weak.upgrade()).is_none());
    }

    #[tokio::test]
    async fn a_cache_stays_under_its_budget_during_the_session() {
        let dir = TestDir::new("images-room");
        let (written, mut writes) = tokio::sync::mpsc::unbounded_channel();
        let cache = ImageCache::new(dir.to_path_buf(), 20, Some(Box::new(move |_| written.send(()).unwrap())));
        for n in 0..5 {
            cache.put(cache.file("o", &n.to_string()), Bytes::from_static(b"123456"));
            writes.recv().await.unwrap();
        }
        for _ in 0..500 {
            if super::cache_size(&dir) <= 20 {
                break;
            }
            tokio::time::sleep(Duration::from_millis(2)).await;
        }
        assert!(super::cache_size(&dir) <= 20);
        cache.set_budget(6);
        for _ in 0..500 {
            if super::cache_size(&dir) <= 6 {
                break;
            }
            tokio::time::sleep(Duration::from_millis(2)).await;
        }
        assert!(super::cache_size(&dir) <= 6);
    }

    #[tokio::test]
    async fn a_chapter_with_every_page_cached_opens_without_the_server() {
        let dir = TestDir::new("images-page-list");
        let images = Images::new(dir.join("images"), dir.join("pages"), CacheLimits::of(300, 300), Box::new(|_| {}));
        let server = url::Url::parse("http://localhost:4567").unwrap();
        let urls: Vec<String> = (0..2).map(|n| format!("/api/v1/manga/1/chapter/7/page/{n}")).collect();
        let down = || async { Err(AppError::Platform("down".to_owned())) };
        assert!(images.chapter_pages(Some(&server), 7, down()).await.is_err());

        assert_eq!(images.chapter_pages(Some(&server), 7, async { Ok(urls.clone()) }).await.unwrap(), urls);
        let list = images.pages.file(&super::origin_label(&server), "pages/7");
        for _ in 0..1000 {
            if list.exists() {
                break;
            }
            tokio::time::sleep(Duration::from_millis(2)).await;
        }
        assert_eq!(images.chapter_pages(Some(&server), 7, down()).await.unwrap(), urls, "the kept list stands in for the server");
        let changed = vec![urls[0].clone()];
        assert_eq!(images.chapter_pages(Some(&server), 7, async { Ok(changed.clone()) }).await.unwrap(), changed, "a missing page asks the server");

        let kept = |age: Duration| serde_json::to_vec(&super::PageList { kept_at: SystemTime::now() - age, urls: urls.clone() }).unwrap();
        for url in &urls {
            crate::core::files::write_disposable(&super::cached_page(&images.pages.dir, &server, url), b"page").unwrap();
        }
        tokio::time::sleep(Duration::from_millis(20)).await;
        fs::write(&list, kept(HOUR)).unwrap();
        let asked = async { panic!("a cached chapter asked the server") };
        assert_eq!(images.chapter_pages(Some(&server), 7, asked).await.unwrap(), urls);
        fs::write(&list, kept(DAY * 2)).unwrap();
        assert_eq!(images.chapter_pages(Some(&server), 7, async { Ok(changed.clone()) }).await.unwrap(), changed, "an old list is asked again");
        let other = url::Url::parse("http://other:4567").unwrap();
        assert!(images.chapter_pages(Some(&other), 7, down()).await.is_err());
    }

    const COVER: &str = "img://localhost/api/v1/manga/3/thumbnail?v=17";
    const ICON: &str = "img://localhost/api/v1/extension/icon/a.apk";
    const EXTERNAL: &str = "img://localhost/external?u=https%3A%2F%2Fs4.anilist.co%2Fcover.jpg";
    const PAGE: &str = "img://localhost/api/v1/manga/3/chapter/12/page/0";
    const SAVED_COVER: &str = "img://localhost/offline/3/cover";
    const SAVED_PAGE: &str = "img://localhost/offline/3/12/0";
    const EVERY: [&str; 6] = [COVER, ICON, EXTERNAL, PAGE, SAVED_COVER, SAVED_PAGE];
    const PATIENCE: Duration = Duration::from_secs(20);

    struct Server {
        saved: OfflineChapterStore,
        answer: Mutex<AppResult<Vec<u8>>>,
        asked: Arc<Mutex<Vec<String>>>,
        answered: Arc<AtomicUsize>,
        open: Arc<Semaphore>,
    }

    impl Server {
        fn download(&self, address: String) -> Download {
            let answer = self.answer.lock().unwrap().as_ref().map(Vec::clone).map_err(AppError::copied);
            let (asked, answered, open) = (Arc::clone(&self.asked), Arc::clone(&self.answered), Arc::clone(&self.open));
            async move {
                asked.lock().unwrap().push(address);
                let _open = open.acquire().await.unwrap();
                answered.fetch_add(1, Ordering::SeqCst);
                answer
            }
            .boxed()
        }
    }

    impl Originals for Server {
        fn saved(&self) -> &OfflineChapterStore {
            &self.saved
        }

        fn server_url(&self) -> Option<url::Url> {
            url::Url::parse("http://server:4567").ok()
        }

        fn server_image(&self, resource: &str) -> Download {
            self.download(resource.to_owned())
        }

        fn web_image(&self, url: url::Url) -> Download {
            self.download(url.into())
        }
    }

    struct Rig {
        dir: TestDir,
        images: Arc<Images>,
        server: Arc<Server>,
        covers_written: Arc<AtomicUsize>,
    }

    impl Rig {
        fn new(name: &str, picture: &[u8]) -> Self {
            let dir = TestDir::new(name);
            let covers_written = Arc::new(AtomicUsize::new(0));
            let written = Arc::clone(&covers_written);
            let on_written = Box::new(move |_: &Path| {
                written.fetch_add(1, Ordering::SeqCst);
            });
            let images = Images::new(dir.join("images"), dir.join("pages"), CacheLimits::of(300, 300), on_written);
            let saved = OfflineChapterStore::new(dir.join("saved"));
            saved.make_chapter_dir(3, 12).unwrap();
            saved.write_page(3, 12, 0, picture).unwrap();
            saved.write_cover(3, picture).unwrap();
            let server = Server {
                saved,
                answer: Mutex::new(Ok(picture.to_vec())),
                asked: Arc::default(),
                answered: Arc::default(),
                open: Arc::new(Semaphore::new(1)),
            };
            Self { dir, images: Arc::new(Images { decodes: NewestFirst::new(1), ..images }), server: Arc::new(server), covers_written }
        }

        fn ask(&self, address: &str) -> JoinHandle<Response<Vec<u8>>> {
            let uri: Uri = address.parse().unwrap();
            let (images, server) = (Arc::clone(&self.images), Arc::clone(&self.server));
            let wanted = images.wanted(&*server, uri.path(), uri.query());
            let ticket = images.ticket(&wanted);
            tokio::spawn(async move { images.answer(&*server, uri.path(), wanted, ticket).await })
        }

        async fn get(&self, address: &str) -> Response<Vec<u8>> {
            ended(self.ask(address)).await
        }

        fn cancel(&self, address: &str) -> bool {
            self.images.cancel(&*self.server, address)
        }

        fn answers(&self, answer: AppResult<Vec<u8>>) {
            *self.server.answer.lock().unwrap() = answer;
        }

        fn asked(&self) -> usize {
            self.server.asked.lock().unwrap().len()
        }

        fn files(&self, cache: &str) -> Vec<PathBuf> {
            super::cache_files(&self.dir.join(cache)).map(|file| file.path()).collect()
        }

        fn original(&self, address: &str) -> PathBuf {
            let uri: Uri = address.parse().unwrap();
            self.images.wanted(&*self.server, uri.path(), uri.query()).unwrap().key().unwrap().0
        }

        async fn waiters(&self, address: &str, count: usize) {
            let file = self.original(address);
            let waiting = || self.images.flights.lock().unwrap().get(&file).and_then(|flight| flight.upgrade()?.strong_count());
            until(|| self.asked() > 0 && waiting() == Some(count + 1)).await;
        }
    }

    async fn ended(request: JoinHandle<Response<Vec<u8>>>) -> Response<Vec<u8>> {
        until(|| request.is_finished()).await;
        request.await.unwrap()
    }

    async fn until(holds: impl Fn() -> bool) {
        let given_up = Instant::now() + PATIENCE;
        while !holds() {
            assert!(Instant::now() < given_up, "it never happened");
            tokio::time::sleep(Duration::from_millis(2)).await;
        }
    }

    fn picture(width: u32, height: u32, tint: u8) -> Vec<u8> {
        let pixels = image::RgbImage::from_fn(width, height, |x, y| image::Rgb([(x * 3) as u8, (y * 2) as u8, tint]));
        let mut bytes = std::io::Cursor::new(Vec::new());
        pixels.write_to(&mut bytes, image::ImageFormat::Png).unwrap();
        bytes.into_inner()
    }

    fn scaled(address: &str, size: &str, fit: &str) -> String {
        format!("{address}{}box={size}&fit={fit}", if address.contains('?') { '&' } else { '?' })
    }

    fn size(response: &Response<Vec<u8>>) -> (u32, u32) {
        let picture = image::load_from_memory(response.body()).unwrap();
        (picture.width(), picture.height())
    }

    fn outline(response: &Response<Vec<u8>>) -> (u16, Vec<(String, String)>) {
        let headers = response.headers().iter().map(|(name, value)| (name.to_string(), value.to_str().unwrap().to_owned())).collect();
        (response.status().as_u16(), headers)
    }

    #[tokio::test]
    async fn a_box_is_answered_with_a_bitmap_of_exactly_that_size() {
        let rig = Rig::new("images-box", &picture(300, 450, 90));
        for address in EVERY {
            for fit in ["cover", "fill"] {
                let response = rig.get(&scaled(address, "187x281", fit)).await;
                assert_eq!((response.status().as_u16(), size(&response)), (200, (187, 281)), "{address} {fit}");
                let kind = if [PAGE, SAVED_PAGE].contains(&address) { "image/png" } else { "image/jpeg" };
                assert_eq!(response.headers()[header::CONTENT_TYPE], kind, "{address}");
            }
        }
    }

    #[tokio::test]
    async fn without_a_box_the_original_comes_back_untouched() {
        let original = picture(30, 45, 90);
        let rig = Rig::new("images-plain", &original);
        for address in EVERY {
            let response = rig.get(address).await;
            assert_eq!(response.body(), &original, "{address}");
            let headers = [("content-type", "image/png"), ("cache-control", "no-store"), ("access-control-allow-origin", "*")];
            assert_eq!(outline(&response), (200, headers.map(|(name, value)| (name.to_owned(), value.to_owned())).to_vec()));
        }
        assert_eq!(rig.get(&format!("{COVER}&fit=cover")).await.body(), &original);
        let asked = [
            "/api/v1/manga/3/thumbnail?v=17",
            "/api/v1/extension/icon/a.apk",
            "https://s4.anilist.co/cover.jpg",
            "/api/v1/manga/3/chapter/12/page/0",
            "/api/v1/manga/3/thumbnail?v=17&fit=cover",
        ];
        assert_eq!(*rig.server.asked.lock().unwrap(), asked);
        assert_eq!(without_shape("fit=cover&&v=1").unwrap(), (None, "fit=cover&&v=1".to_owned()));
    }

    #[tokio::test]
    async fn a_box_leaves_the_rest_of_the_address_alone() {
        let rig = Rig::new("images-address", b"");
        let parts = |address: &str| {
            let uri: Uri = address.parse().unwrap();
            match rig.images.wanted(&*rig.server, uri.path(), uri.query()).unwrap().source {
                Source::Offline(file) => (file, None),
                Source::External { url, file } => (file, Some((url.to_string(), false, false))),
                Source::Server { resource, file, fresh, versioned, .. } => (file, Some((resource, fresh, versioned))),
            }
        };
        let fresh = format!("{PAGE}?fresh");
        let several = format!("{ICON}?x=1&v=2");
        for address in EVERY.into_iter().chain([fresh.as_str(), several.as_str()]) {
            assert_eq!(parts(&scaled(address, "187x281", "cover")), parts(address), "{address}");
        }
        assert_eq!(parts("img://localhost/api/v1/manga/3/thumbnail?box=1x1&v=17&fit=fill"), parts(COVER));
    }

    #[tokio::test]
    async fn a_malformed_box_or_fit_is_a_bad_request() {
        let rig = Rig::new("images-malformed", b"");
        for query in [
            "box=187x281", "box&fit=cover", "box=&fit=cover", "box=187&fit=cover", "box=0x281&fit=cover", "box=-1x5&fit=cover",
            "box=187x281&fit=contain", "box=187x281&fit", "box=187x281&box=1x1&fit=cover", "box=187x281&fit=cover&fit=fill",
            "box=99999999999x1&fit=cover", "box=187%78281&fit=cover",
        ] {
            for address in EVERY {
                let address = format!("{address}{}{query}", if address.contains('?') { '&' } else { '?' });
                assert_eq!(rig.get(&address).await.status(), 400, "{address}");
                assert!(!rig.cancel(&address));
            }
        }
        assert_eq!(rig.asked(), 0);
    }

    #[tokio::test]
    async fn a_scaled_request_shares_the_running_fetch_and_then_the_cache() {
        for address in [COVER, PAGE, EXTERNAL] {
            let rig = Rig::new("images-share", &picture(60, 90, 90));
            let closed = rig.server.open.acquire().await.unwrap();
            let (plain, small) = (rig.ask(address), rig.ask(&scaled(address, "20x30", "cover")));
            rig.waiters(address, 2).await;
            drop(closed);
            assert_eq!(size(&ended(plain).await), (60, 90));
            assert_eq!(size(&ended(small).await), (20, 30));
            until(|| rig.original(address).exists()).await;
            assert_eq!(size(&rig.get(&scaled(address, "10x15", "fill")).await), (10, 15));
            assert_eq!(rig.asked(), 1, "{address}");
        }
    }

    #[tokio::test]
    async fn a_scaled_request_fails_and_falls_back_like_the_original() {
        let rig = Rig::new("images-errors", &picture(60, 90, 90));
        let errors = [
            (AppError::connection(ConnectionError::Unreachable, "down"), 502),
            (AppError::connection(ConnectionError::Unauthorized, "sign in"), 502),
            (AppError::Status(500), 500),
            (AppError::Validation("bad".to_owned()), 400),
        ];
        for (error, status) in errors {
            let kind = error.connection_error();
            rig.answers(Err(error));
            for address in [COVER, ICON, PAGE, EXTERNAL] {
                let (plain, small) = (rig.get(address).await, rig.get(&scaled(address, "20x30", "cover")).await);
                assert_eq!(outline(&small), outline(&plain), "{address}");
                assert_eq!(small.status(), status);
                assert_eq!(small.headers().get(CONNECTION_HEADER).map(|value| value.to_str().unwrap()), kind.map(ConnectionError::as_str));
            }
        }
        let gone = "img://localhost/offline/3/12/7";
        assert_eq!(outline(&rig.get(&scaled(gone, "20x30", "cover")).await), outline(&rig.get(gone).await));
        assert_eq!(rig.get(gone).await.status(), 404);

        rig.answers(Ok(picture(60, 90, 90)));
        assert_eq!(rig.get(ICON).await.status(), 200);
        until(|| rig.covers_written.load(Ordering::SeqCst) == 1).await;
        rig.answers(Err(AppError::connection(ConnectionError::Timeout, "slow")));
        assert_eq!(rig.get(ICON).await.body(), &picture(60, 90, 90));
        assert_eq!(size(&rig.get(&scaled(ICON, "20x30", "cover")).await), (20, 30));
    }

    #[tokio::test]
    async fn a_scaled_cover_is_kept_with_the_covers_but_is_not_one() {
        let rig = Rig::new("images-kept", &picture(60, 90, 90));
        let small = scaled(COVER, "20x30", "cover");
        let made = rig.get(&small).await;
        let covers = &rig.images.covers;
        let kept = covers.scaled_file(&picture(60, 90, 90), Shape::parse("20x30", "cover").unwrap());
        assert_eq!(&fs::read(&kept).unwrap(), made.body());
        let both = made.body().len() + picture(60, 90, 90).len();
        until(|| covers.held.load(Ordering::SeqCst) == both as u64).await;
        assert_eq!((rig.covers_written.load(Ordering::SeqCst), super::cache_size(&covers.dir)), (1, both as u64));
        fs::write(&kept, b"kept").unwrap();
        let busy = rig.images.decodes.enter().await;
        assert_eq!(rig.get(&small).await.body(), b"kept", "it neither decodes again nor waits for a turn to");
        drop(busy);

        for same_picture in [SAVED_COVER, EXTERNAL] {
            assert_eq!(rig.get(&scaled(same_picture, "20x30", "cover")).await.body(), b"kept", "{same_picture}");
        }
        for other in [scaled(COVER, "20x30", "fill"), scaled(COVER, "30x20", "cover")] {
            assert_ne!(rig.get(&other).await.body(), b"kept");
        }
        until(|| rig.covers_written.load(Ordering::SeqCst) == 2).await;
        assert_eq!(rig.files("images").len(), 5, "two originals and three bitmaps");
        assert!(rig.files("pages").is_empty());

        covers.set_budget(1);
        until(|| rig.files("images").is_empty()).await;
    }

    #[tokio::test]
    async fn keeping_a_bitmap_prunes_a_full_cache() {
        let rig = Rig::new("images-full", &picture(60, 90, 90));
        let covers = &rig.images.covers;
        covers.budget.store(1000, Ordering::SeqCst);
        let old = covers.file("o", "old");
        crate::core::files::write_disposable(&old, &[7; 900]).unwrap();
        covers.held.store(900, Ordering::SeqCst);
        aged(&old, HOUR);
        covers.keep(&covers.file("o", "new"), &[7; 200]);
        until(|| !old.exists()).await;
        assert!(covers.file("o", "new").exists());
        assert_eq!(rig.covers_written.load(Ordering::SeqCst), 0);
    }

    #[tokio::test]
    async fn a_scaled_page_is_never_kept() {
        let rig = Rig::new("images-page", &picture(60, 90, 90));
        for address in [SAVED_PAGE, PAGE] {
            assert_eq!(size(&rig.get(&scaled(address, "20x30", "fill")).await), (20, 30));
        }
        let original = rig.original(PAGE);
        until(|| original.exists()).await;
        assert_eq!(fs::read(&original).unwrap(), picture(60, 90, 90));
        assert_eq!(rig.files("pages"), [original]);
        assert!(rig.files("images").is_empty());
    }

    #[tokio::test]
    async fn a_changed_picture_never_shows_its_old_bitmap() {
        let rig = Rig::new("images-changed", &picture(60, 90, 10));
        let small = scaled(ICON, "20x30", "cover");
        let blue = |response: Response<Vec<u8>>| image::load_from_memory(response.body()).unwrap().into_rgb8()[(10, 15)].0[2];
        assert!(blue(rig.get(&small).await) < 40);
        rig.answers(Ok(picture(60, 90, 240)));
        assert!(blue(rig.get(&small).await) > 200);
    }

    #[tokio::test]
    async fn a_picture_that_cannot_be_scaled_comes_back_as_it_is() {
        let avif = b"\0\0\0\x1cftypavif\0\0\0\0avifmif1".to_vec();
        let broken = picture(60, 90, 90)[..200].to_vec();
        for (original, small) in [(avif, "20x30"), (broken, "20x30"), (picture(60, 90, 90), "60x90")] {
            let rig = Rig::new("images-unscaled", &original);
            for address in EVERY {
                let (plain, small) = (rig.get(address).await, rig.get(&scaled(address, small, "cover")).await);
                assert_eq!(small.body(), &original);
                assert_eq!(outline(&small), outline(&plain));
            }
        }
    }

    #[tokio::test]
    async fn a_cancel_ends_only_a_request_for_the_same_picture_box_and_fit() {
        let rig = Rig::new("images-cancel", &picture(60, 90, 90));
        for address in [PAGE, COVER, EXTERNAL] {
            let closed = rig.server.open.acquire().await.unwrap();
            let (cover, fill, wider) = (scaled(address, "20x30", "cover"), scaled(address, "20x30", "fill"), scaled(address, "21x30", "cover"));
            let (plain, first, second) = (rig.ask(address), rig.ask(&cover), rig.ask(&cover));
            let others = [rig.ask(&fill), rig.ask(&wider)];
            rig.waiters(address, 5).await;

            assert!(rig.cancel(&cover));
            assert_eq!(ended(first).await.status(), 500, "the oldest one");
            rig.waiters(address, 4).await;
            assert!(!second.is_finished());
            assert!(rig.cancel(&cover));
            assert_eq!(ended(second).await.status(), 500);
            assert!(!rig.cancel(&cover), "none is left");
            rig.waiters(address, 3).await;
            assert!(rig.cancel(address));
            assert_eq!(ended(plain).await.status(), 500);
            assert!(!rig.cancel(address), "a scaled request isn't one for the original");
            rig.waiters(address, 2).await;

            drop(closed);
            for (other, expected) in others.into_iter().zip([(20, 30), (21, 30)]) {
                assert_eq!(size(&ended(other).await), expected);
            }
            until(|| rig.images.tickets.open.lock().unwrap().is_empty()).await;
            rig.server.asked.lock().unwrap().clear();
        }
        assert_eq!(rig.server.answered.load(Ordering::SeqCst), 3, "one fetch for each picture");
    }

    #[tokio::test]
    async fn a_cancelled_scaled_request_drops_the_fetch_only_when_nobody_else_waits() {
        let rig = Rig::new("images-cancel-fetch", &picture(60, 90, 90));
        let small = scaled(PAGE, "20x30", "fill");
        let closed = rig.server.open.acquire().await.unwrap();
        let (loader, sharp) = (rig.ask(PAGE), rig.ask(&small));
        rig.waiters(PAGE, 2).await;
        assert!(rig.cancel(&small));
        assert_eq!(ended(sharp).await.status(), 500);
        rig.waiters(PAGE, 1).await;
        drop(closed);
        assert_eq!(size(&ended(loader).await), (60, 90));
        assert_eq!((rig.asked(), rig.server.answered.load(Ordering::SeqCst)), (1, 1));

        let small = scaled(ICON, "20x30", "cover");
        let closed = rig.server.open.acquire().await.unwrap();
        let alone = rig.ask(&small);
        rig.waiters(ICON, 1).await;
        assert!(rig.cancel(&small));
        assert_eq!(ended(alone).await.status(), 500);
        assert!(rig.images.flights.lock().unwrap().values().all(|flight| flight.upgrade().is_none()));
        drop(closed);
        assert_eq!(size(&rig.get(ICON).await), (60, 90));
        assert_eq!((rig.asked(), rig.server.answered.load(Ordering::SeqCst)), (3, 2), "the abandoned fetch never finished");
    }

    #[tokio::test]
    async fn a_saved_picture_can_be_cancelled_while_it_waits_for_its_bitmap() {
        let rig = Rig::new("images-cancel-saved", &picture(60, 90, 90));
        let busy = rig.images.decodes.enter().await;
        for address in [SAVED_PAGE, SAVED_COVER] {
            let (small, other) = (scaled(address, "20x30", "fill"), scaled(address, "20x30", "cover"));
            let (first, second) = (rig.ask(&small), rig.ask(&other));
            assert!(!rig.cancel(address), "the original of a saved picture has nothing to wait for");
            assert!(rig.cancel(&small));
            assert_eq!(ended(first).await.status(), 500);
            assert_eq!(rig.get(address).await.status(), 200);
            assert!(!second.is_finished());
            assert!(rig.cancel(&other));
            assert_eq!(ended(second).await.status(), 500);
        }
        drop(busy);
        assert!(rig.files("images").is_empty(), "nothing was scaled");
        assert_eq!(size(&rig.get(&scaled(SAVED_PAGE, "20x30", "fill")).await), (20, 30), "the turns are all back");
    }

    #[tokio::test]
    async fn the_newest_bitmap_is_made_first_and_an_abandoned_one_never() {
        let rig = Rig::new("images-newest", b"");
        let shape = Shape::parse("20x30", "cover").unwrap();
        let originals = [10, 90, 170, 250].map(|tint| Bytes::from(picture(60, 90, tint)));
        for (abandoned, first) in [(3, 2), (2, 3), (0, 3)] {
            let one_file = rig.images.covers.file("o", &abandoned.to_string());
            let busy = rig.images.decodes.enter().await;
            let ask = |original: &Bytes| {
                let mut answer = Box::pin(rig.images.scale(original.clone(), shape, Encoding::Quick, Some(one_file.clone())));
                assert!((&mut answer).now_or_never().is_none(), "no turn is free");
                answer
            };
            let mut waiting: Vec<_> = originals.iter().map(ask).collect();
            drop(waiting.remove(abandoned));
            drop(busy);
            let made = resample::render(&originals[first], shape, Encoding::Quick).unwrap().unwrap();
            let answers = tokio::time::timeout(PATIENCE, join_all(waiting)).await.expect("every one of them gets a turn");
            assert!(answers.iter().all(|answer| *answer == made), "the others find what the first turn kept");
        }
    }
}
