use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};

use crate::error::{AppError, AppResult};

#[cfg(test)]
pub struct TestDir(PathBuf);

#[cfg(test)]
impl TestDir {
    pub fn new(name: &str) -> Self {
        let dir = std::env::temp_dir().join(format!("bunko-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap_or_default();
        Self(dir)
    }
}

#[cfg(test)]
impl std::ops::Deref for TestDir {
    type Target = Path;
    fn deref(&self) -> &Path {
        &self.0
    }
}

#[cfg(test)]
impl AsRef<Path> for TestDir {
    fn as_ref(&self) -> &Path {
        &self.0
    }
}

#[cfg(test)]
impl Drop for TestDir {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

pub const SCRATCH_SUFFIX: &str = ".part";

fn scratch_path(base: &Path, ext: &str) -> PathBuf {
    static SEQ: AtomicU64 = AtomicU64::new(0);
    let n = SEQ.fetch_add(1, Ordering::Relaxed);
    let name = base
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_default();
    base.with_file_name(format!(
        "{name}.{}-{n}.{ext}{SCRATCH_SUFFIX}",
        std::process::id()
    ))
}

pub fn read_optional(path: &Path) -> AppResult<Option<String>> {
    match fs::read_to_string(path) {
        Ok(text) => Ok(Some(text)),
        Err(err) if err.kind() == std::io::ErrorKind::NotFound => Ok(None),
        Err(err) => Err(err.into()),
    }
}

pub fn remove_optional(path: &Path) -> AppResult<()> {
    match fs::remove_file(path) {
        Err(err) if err.kind() != std::io::ErrorKind::NotFound => Err(err.into()),
        _ => Ok(()),
    }
}

pub fn write_atomic(dest: &Path, bytes: &[u8]) -> AppResult<()> {
    replace_with(dest, bytes, fs::OpenOptions::new().write(true).create(true).truncate(true), Durability::Synced)
}

pub fn write_disposable(dest: &Path, bytes: &[u8]) -> AppResult<()> {
    if let Some(dir) = dest.parent() {
        fs::create_dir_all(dir)?;
    }
    write_disposable_in_place(dest, bytes)
}

pub fn write_disposable_in_place(dest: &Path, bytes: &[u8]) -> AppResult<()> {
    replace_with(dest, bytes, fs::OpenOptions::new().write(true).create(true).truncate(true), Durability::Unsynced)
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Durability {
    Synced,
    Unsynced,
}

pub fn write_private(dest: &Path, bytes: &[u8]) -> AppResult<()> {
    let mut opts = fs::OpenOptions::new();
    opts.write(true).create(true).truncate(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }
    replace_with(dest, bytes, &opts, Durability::Synced)
}

fn replace_with(dest: &Path, bytes: &[u8], opts: &fs::OpenOptions, durability: Durability) -> AppResult<()> {
    let tmp = scratch_path(dest, "tmp");
    let written = opts
        .open(&tmp)
        .and_then(|mut f| {
            f.write_all(bytes)?;
            if durability == Durability::Synced {
                f.sync_all()?;
            }
            Ok(())
        })
        .and_then(|()| fs::rename(&tmp, dest));
    if written.is_err() {
        let _ = fs::remove_file(&tmp);
    }
    Ok(written?)
}

const PROGRESS_STEPS: u64 = 100;

#[derive(Debug, Default)]
struct Progress {
    step: u64,
}

impl Progress {
    fn advance(&mut self, done: u64, total: u64) -> Option<f32> {
        let step = u64::try_from(u128::from(done) * u128::from(PROGRESS_STEPS) / u128::from(total.max(1))).map_or(PROGRESS_STEPS - 1, |step| step.min(PROGRESS_STEPS - 1));
        if step <= self.step {
            return None;
        }
        self.step = step;
        Some(step as f32 / PROGRESS_STEPS as f32)
    }
}

pub async fn download_to(
    response: reqwest::Response,
    dest: &Path,
    limit: u64,
    on_progress: impl FnMut(Option<f32>),
) -> AppResult<()> {
    let total = response.content_length().filter(|&n| n > 0);
    if total.is_some_and(|n| n > limit) {
        return Err(AppError::TooLarge(limit));
    }
    let saved = save_body(response, dest, total, limit, on_progress).await;
    if saved.is_err() {
        let _ = tokio::fs::remove_file(dest).await;
    }
    saved
}

async fn save_body(
    mut response: reqwest::Response,
    dest: &Path,
    total: Option<u64>,
    limit: u64,
    mut on_progress: impl FnMut(Option<f32>),
) -> AppResult<()> {
    use tokio::io::AsyncWriteExt;
    let mut file = tokio::fs::File::create(dest).await?;
    let mut written: u64 = 0;
    let mut shown = Progress::default();
    on_progress(None);
    while let Some(chunk) = response.chunk().await? {
        written += chunk.len() as u64;
        if written > limit {
            return Err(AppError::TooLarge(limit));
        }
        file.write_all(&chunk).await?;
        if let Some(fraction) = total.and_then(|n| shown.advance(written, n)) {
            on_progress(Some(fraction));
        }
    }
    file.flush().await?;
    file.sync_all().await?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_replaced_file_is_whole_and_no_scratch_is_left() {
        let dir = TestDir::new("files");
        let dest = dir.join("settings.json");
        fs::write(&dest, b"old").unwrap();
        write_atomic(&dest, b"new contents").unwrap();
        assert_eq!(fs::read(&dest).unwrap(), b"new contents");
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);

        let missing = dir.join("no-such-dir").join("x.json");
        assert!(write_atomic(&missing, b"x").is_err());
        assert_eq!(fs::read(&dest).unwrap(), b"new contents");
    }

    #[test]
    fn a_disposable_file_makes_its_folder_and_leaves_no_scratch() {
        let dir = TestDir::new("files-disposable");
        let dest = dir.join("ab").join("cdef");
        write_disposable(&dest, b"one").unwrap();
        write_disposable(&dest, b"two").unwrap();
        assert_eq!(fs::read(&dest).unwrap(), b"two");
        assert_eq!(fs::read_dir(dir.join("ab")).unwrap().count(), 1);
    }

    #[test]
    fn download_progress_moves_in_whole_steps_and_stops_short_of_done() {
        let mut shown = Progress::default();
        let total = 10_000_u64;
        let sent: Vec<f32> = (1..=total / 7 + 1).filter_map(|chunk| shown.advance((chunk * 7).min(total), total)).collect();
        assert_eq!(sent.len(), 99);
        assert_eq!(sent.first(), Some(&0.01));
        assert_eq!(sent.last(), Some(&0.99));
        assert!(sent.windows(2).all(|w| w[1] > w[0]));
    }

    #[cfg(unix)]
    #[test]
    fn a_private_file_is_owner_only() {
        use std::os::unix::fs::PermissionsExt;
        let dir = TestDir::new("files-private");
        let dest = dir.join("secrets.json");
        fs::write(&dest, b"old").unwrap();
        write_private(&dest, b"{}").unwrap();
        assert_eq!(fs::read(&dest).unwrap(), b"{}");
        assert_eq!(fs::metadata(&dest).unwrap().permissions().mode() & 0o777, 0o600);
    }

    #[tokio::test]
    async fn a_download_that_breaks_off_leaves_no_file() {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        async fn answer(reply: &'static [u8]) -> reqwest::Response {
            let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
            let port = listener.local_addr().unwrap().port();
            tokio::spawn(async move {
                let (mut stream, _) = listener.accept().await.unwrap();
                let mut buffer = [0u8; 1024];
                let _ = stream.read(&mut buffer).await;
                let _ = stream.write_all(reply).await;
                let _ = stream.shutdown().await;
            });
            reqwest::Client::builder().no_proxy().build().unwrap().get(format!("http://127.0.0.1:{port}/")).send().await.unwrap()
        }

        let dir = TestDir::new("files-download");
        let dest = dir.join("backup.tachibk");
        let whole = answer(b"HTTP/1.1 200 OK\r\ncontent-length: 5\r\n\r\nwhole").await;
        download_to(whole, &dest, 100, |_| {}).await.unwrap();
        assert_eq!(fs::read(&dest).unwrap(), b"whole");

        let broken = answer(b"HTTP/1.1 200 OK\r\ncontent-length: 100\r\n\r\nshort").await;
        assert!(download_to(broken, &dest, 100, |_| {}).await.is_err());
        assert!(!dest.exists());

        let long = answer(b"HTTP/1.1 200 OK\r\ntransfer-encoding: chunked\r\n\r\n5\r\nwhole\r\n0\r\n\r\n").await;
        assert!(matches!(download_to(long, &dest, 4, |_| {}).await, Err(AppError::TooLarge(4))));
        assert!(!dest.exists());
    }
}
