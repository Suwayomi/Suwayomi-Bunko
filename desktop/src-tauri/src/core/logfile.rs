use std::fs::{self, File, OpenOptions};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, MutexGuard, PoisonError};

use crate::core::budget::MAX_LOG_BYTES;

pub fn log_path() -> Option<PathBuf> {
    Some(
        crate::platform::dirs::bases()?
            .state
            .join(crate::state::APP_IDENTIFIER)
            .join("bunko.log"),
    )
}

fn rotated(path: &Path) -> PathBuf {
    let mut name = path.file_name().unwrap_or_default().to_os_string();
    name.push(".1");
    path.with_file_name(name)
}

fn open_append(path: &Path) -> io::Result<File> {
    let mut opts = OpenOptions::new();
    opts.create(true).append(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }
    opts.open(path)
}

pub struct LogFile {
    path: PathBuf,
    inner: Mutex<(File, u64)>,
}

impl LogFile {
    pub fn open(path: &Path) -> io::Result<Self> {
        if let Some(dir) = path.parent() {
            fs::create_dir_all(dir)?;
        }
        let file = open_append(path)?;
        let len = file.metadata().map_or(0, |m| m.len());
        let log = Self {
            path: path.to_path_buf(),
            inner: Mutex::new((file, len)),
        };
        if len >= MAX_LOG_BYTES {
            log.rotate(&mut log.lock())?;
        }
        Ok(log)
    }

    fn lock(&self) -> MutexGuard<'_, (File, u64)> {
        self.inner.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn rotate(&self, inner: &mut (File, u64)) -> io::Result<()> {
        fs::rename(&self.path, rotated(&self.path))?;
        *inner = (open_append(&self.path)?, 0);
        Ok(())
    }

    fn write_all(&self, buf: &[u8]) -> io::Result<()> {
        let mut inner = self.lock();
        if inner.1 + buf.len() as u64 > MAX_LOG_BYTES {
            let _ = self.rotate(&mut inner);
        }
        inner.0.write_all(buf)?;
        inner.1 += buf.len() as u64;
        Ok(())
    }
}

pub struct LogWriter<'a>(&'a LogFile);

impl Write for LogWriter<'_> {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        self.0.write_all(buf)?;
        Ok(buf.len())
    }

    fn flush(&mut self) -> io::Result<()> {
        Ok(())
    }
}

impl<'a> tracing_subscriber::fmt::MakeWriter<'a> for LogFile {
    type Writer = LogWriter<'a>;

    fn make_writer(&'a self) -> Self::Writer {
        LogWriter(self)
    }
}

fn crash_record(
    payload: &(dyn std::any::Any + Send),
    location: Option<&std::panic::Location<'_>>,
) -> String {
    let message = payload
        .downcast_ref::<&str>()
        .map(|s| (*s).to_owned())
        .or_else(|| payload.downcast_ref::<String>().cloned())
        .unwrap_or_else(|| "(no message)".to_owned());
    let place = location.map_or_else(|| "unknown place".to_owned(), |l| format!("{}:{}", l.file(), l.line()));
    let thread = std::thread::current();
    let thread = thread.name().unwrap_or("unnamed");
    format!(
        "{} CRASH bunko {}: thread '{thread}' panicked at {place}: {message}\n",
        chrono::Local::now().format("%Y-%m-%dT%H:%M:%S%.3f%:z"),
        env!("CARGO_PKG_VERSION"),
    )
}

pub fn install_panic_hook(path: PathBuf) {
    let default = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        if let Ok(mut file) = open_append(&path) {
            let _ = file.write_all(crash_record(info.payload(), info.location()).as_bytes());
        }
        default(info);
    }));
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tmp(name: &str) -> (crate::core::files::TestDir, PathBuf) {
        let d = crate::core::files::TestDir::new(&format!("log-{name}"));
        let p = d.join("logs").join("bunko.log");
        (d, p)
    }

    #[test]
    fn a_crash_record_names_the_message_and_place() {
        let here = std::panic::Location::caller();
        let line = crash_record(&"boom", Some(here));
        assert!(line.contains("CRASH bunko"), "{line}");
        assert!(line.contains(&format!("panicked at {}:", file!())), "{line}");
        assert!(line.ends_with(": boom\n"), "{line}");
        let owned: String = "owned".to_owned();
        assert!(crash_record(&owned, None).contains("unknown place: owned"));
    }

    #[test]
    fn creates_the_folder_and_appends() {
        let (_dir, p) = tmp("append");
        let log = LogFile::open(&p).unwrap();
        log.write_all(b"one\n").unwrap();
        drop(log);
        let log = LogFile::open(&p).unwrap();
        log.write_all(b"two\n").unwrap();
        assert_eq!(fs::read_to_string(&p).unwrap(), "one\ntwo\n");
    }

    #[test]
    fn rotates_past_the_cap_and_keeps_one_old_file() {
        let (_dir, p) = tmp("rotate");
        let log = LogFile::open(&p).unwrap();
        let line = vec![b'x'; (MAX_LOG_BYTES / 2) as usize];
        log.write_all(&line).unwrap();
        log.write_all(&line).unwrap();
        log.write_all(b"after\n").unwrap();
        assert_eq!(fs::read_to_string(&p).unwrap(), "after\n");
        assert_eq!(fs::metadata(rotated(&p)).unwrap().len(), MAX_LOG_BYTES);
    }

    #[test]
    fn logging_goes_on_after_a_panic_while_the_lock_was_held() {
        let (_dir, p) = tmp("poison");
        let log = std::sync::Arc::new(LogFile::open(&p).unwrap());
        let held = std::sync::Arc::clone(&log);
        let _ = std::thread::spawn(move || {
            let _guard = held.inner.lock().unwrap();
            panic!("while writing");
        })
        .join();
        assert!(log.inner.is_poisoned());
        log.write_all(b"still here\n").unwrap();
        assert_eq!(fs::read_to_string(&p).unwrap(), "still here\n");
    }

    #[test]
    fn an_oversized_file_is_rotated_at_start() {
        let (_dir, p) = tmp("start");
        fs::create_dir_all(p.parent().unwrap()).unwrap();
        fs::write(&p, vec![b'x'; MAX_LOG_BYTES as usize]).unwrap();
        let _log = LogFile::open(&p).unwrap();
        assert_eq!(fs::metadata(&p).unwrap().len(), 0);
        assert!(rotated(&p).exists());
    }
}
