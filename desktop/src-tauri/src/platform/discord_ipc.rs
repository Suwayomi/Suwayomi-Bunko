use std::time::Duration;

use serde_json::{json, Value};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, ReadHalf, WriteHalf};
use tokio::sync::mpsc;
use tokio::task::AbortHandle;

use crate::core::budget::MAX_LOCAL_MESSAGE_BYTES;
use crate::error::{AppError, AppResult};

const OP_HANDSHAKE: u32 = 0;
const OP_FRAME: u32 = 1;
const OP_CLOSE: u32 = 2;
const OP_PING: u32 = 3;
const OP_PONG: u32 = 4;
const REPLY_TIMEOUT: Duration = Duration::from_secs(10);
const PIPES: u8 = 10;
const PIPE_OVERRIDE: &str = "BUNKO_DESKTOP_DISCORD_PIPE";

trait Stream: AsyncRead + AsyncWrite + Unpin + Send {}
impl<T: AsyncRead + AsyncWrite + Unpin + Send> Stream for T {}

type Frame = (u32, Value);

pub struct DiscordIpc {
    writer: WriteHalf<Box<dyn Stream>>,
    frames: mpsc::Receiver<AppResult<Frame>>,
    reader: AbortHandle,
    nonce: u64,
}

fn closed(message: impl Into<String>) -> AppError {
    AppError::Platform(message.into())
}

fn encode(op: u32, body: &Value) -> AppResult<Vec<u8>> {
    let payload = serde_json::to_vec(body)?;
    let len = u32::try_from(payload.len()).map_err(|_| closed("Discord frame too large"))?;
    let mut frame = Vec::with_capacity(8 + payload.len());
    frame.extend_from_slice(&op.to_le_bytes());
    frame.extend_from_slice(&len.to_le_bytes());
    frame.extend_from_slice(&payload);
    Ok(frame)
}

async fn read_frame(reader: &mut ReadHalf<Box<dyn Stream>>) -> AppResult<Frame> {
    let mut header = [0u8; 8];
    reader.read_exact(&mut header).await?;
    let op = u32::from_le_bytes([header[0], header[1], header[2], header[3]]);
    let len = u32::from_le_bytes([header[4], header[5], header[6], header[7]]) as usize;
    if len > MAX_LOCAL_MESSAGE_BYTES {
        return Err(closed("Discord sent an oversized frame"));
    }
    let mut payload = vec![0u8; len];
    reader.read_exact(&mut payload).await?;
    Ok((op, serde_json::from_slice(&payload)?))
}

fn rejection(body: &Value) -> Option<String> {
    (body.get("evt").and_then(Value::as_str) == Some("ERROR")).then(|| error_message(body))
}

fn error_message(body: &Value) -> String {
    body.pointer("/data/message")
        .or_else(|| body.get("message"))
        .and_then(Value::as_str)
        .unwrap_or("Discord closed the connection")
        .to_owned()
}

impl DiscordIpc {
    pub async fn connect(client_id: &str) -> AppResult<Self> {
        let candidates = crate::core::blocking::blocking(discord_ipc_paths).await.unwrap_or_default();
        Self::connect_any(candidates, client_id).await
    }

    async fn connect_any(candidates: Vec<Candidate>, client_id: &str) -> AppResult<Self> {
        let mut failure = closed("Discord isn't running");
        for candidate in candidates {
            let stream = match open(&candidate).await {
                Ok(stream) => stream,
                Err(err) => {
                    if !matches!(err.kind(), std::io::ErrorKind::NotFound) {
                        failure = closed(format!("Discord's socket refused the connection: {err}"));
                    }
                    continue;
                }
            };
            match Self::handshake(stream, client_id).await {
                Ok(ipc) => return Ok(ipc),
                Err(err) => {
                    tracing::debug!("Discord: {} failed the handshake: {err}", candidate.display());
                    failure = err;
                }
            }
        }
        Err(failure)
    }

    async fn handshake(stream: Box<dyn Stream>, client_id: &str) -> AppResult<Self> {
        let (mut reader, writer) = tokio::io::split(stream);
        let (sender, frames) = mpsc::channel(16);
        let task = tokio::spawn(async move {
            loop {
                let frame = read_frame(&mut reader).await;
                let failed = frame.is_err();
                if sender.send(frame).await.is_err() || failed {
                    return;
                }
            }
        });
        let mut ipc = Self { writer, frames, reader: task.abort_handle(), nonce: 0 };
        ipc.send(OP_HANDSHAKE, &json!({ "v": 1, "client_id": client_id })).await?;
        let ready = tokio::time::timeout(REPLY_TIMEOUT, ipc.next()).await.map_err(|_| closed("Discord didn't answer"))??;
        if ready.get("evt").and_then(Value::as_str) != Some("READY") {
            return Err(closed(error_message(&ready)));
        }
        Ok(ipc)
    }

    async fn send(&mut self, op: u32, body: &Value) -> AppResult<()> {
        let frame = encode(op, body)?;
        self.writer.write_all(&frame).await?;
        self.writer.flush().await?;
        Ok(())
    }

    pub async fn next(&mut self) -> AppResult<Value> {
        loop {
            let Some(frame) = self.frames.recv().await else {
                return Err(closed("Discord closed the connection"));
            };
            match frame? {
                (OP_PING, body) => self.send(OP_PONG, &body).await?,
                (OP_CLOSE, body) => return Err(closed(error_message(&body))),
                (OP_FRAME, body) => return Ok(body),
                _ => {}
            }
        }
    }

    pub async fn set_activity<T: serde::Serialize + Sync>(&mut self, activity: Option<&T>) -> AppResult<()> {
        self.nonce += 1;
        let nonce = self.nonce.to_string();
        let command = json!({
            "cmd": "SET_ACTIVITY",
            "args": { "pid": std::process::id(), "activity": activity },
            "nonce": nonce,
        });
        self.send(OP_FRAME, &command).await?;
        let reply = async {
            loop {
                let body = self.next().await?;
                if body.get("nonce").and_then(Value::as_str) != Some(nonce.as_str()) {
                    continue;
                }
                return match rejection(&body) {
                    Some(reason) => Err(closed(reason)),
                    None => Ok(()),
                };
            }
        };
        tokio::time::timeout(REPLY_TIMEOUT, reply).await.map_err(|_| closed("Discord didn't answer"))?
    }

    pub async fn close(mut self) {
        let _ = self.send(OP_CLOSE, &json!({})).await;
        let _ = self.writer.shutdown().await;
        self.reader.abort();
    }
}

impl Drop for DiscordIpc {
    fn drop(&mut self) {
        self.reader.abort();
    }
}

type Candidate = std::path::PathBuf;

fn overrides() -> Vec<Candidate> {
    std::env::var_os(PIPE_OVERRIDE)
        .filter(|value| !value.is_empty())
        .map(|value| std::env::split_paths(&value).filter(|p| !p.as_os_str().is_empty()).collect())
        .unwrap_or_default()
}

#[cfg(unix)]
fn discord_ipc_paths() -> Vec<Candidate> {
    use std::path::PathBuf;
    let mut roots: Vec<PathBuf> = ["XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"]
        .iter()
        .filter_map(|key| std::env::var_os(key).filter(|v| !v.is_empty()).map(PathBuf::from))
        .collect();
    roots.push(PathBuf::from("/tmp"));
    let mut dirs: Vec<PathBuf> = Vec::new();
    for root in &roots {
        for dir in socket_dirs(root) {
            if !dirs.contains(&dir) {
                dirs.push(dir);
            }
        }
    }
    let mut candidates = overrides();
    for dir in dirs {
        for n in 0..PIPES {
            let path = dir.join(format!("discord-ipc-{n}"));
            if !candidates.contains(&path) && is_socket(&path) {
                candidates.push(path);
            }
        }
    }
    candidates
}

#[cfg(unix)]
fn is_socket(path: &std::path::Path) -> bool {
    use std::os::unix::fs::FileTypeExt;
    std::fs::metadata(path).is_ok_and(|meta| meta.file_type().is_socket())
}

#[cfg(unix)]
fn socket_dirs(root: &std::path::Path) -> Vec<std::path::PathBuf> {
    use std::path::{Path, PathBuf};
    let sorted = |dir: &Path, keep: &dyn Fn(&std::fs::DirEntry) -> bool| -> Vec<PathBuf> {
        let mut found: Vec<PathBuf> = std::fs::read_dir(dir)
            .map(|entries| entries.flatten().filter(|e| keep(e)).map(|e| e.path()).collect())
            .unwrap_or_default();
        found.sort();
        found
    };
    let is_dir = |e: &std::fs::DirEntry| e.path().is_dir();
    let mut dirs = vec![root.to_path_buf()];
    dirs.extend(sorted(&root.join("app"), &is_dir));
    dirs.extend(sorted(&root.join(".flatpak"), &is_dir).into_iter().map(|d| d.join("xdg-run")));
    dirs.extend(sorted(root, &|e| is_dir(e) && e.file_name().to_string_lossy().starts_with("snap.discord")));
    dirs
}

#[cfg(windows)]
fn discord_ipc_paths() -> Vec<Candidate> {
    let mut candidates = overrides();
    for n in 0..PIPES {
        let pipe = Candidate::from(format!(r"\\.\pipe\discord-ipc-{n}"));
        if !candidates.contains(&pipe) {
            candidates.push(pipe);
        }
    }
    candidates
}

#[cfg(not(any(unix, windows)))]
fn discord_ipc_paths() -> Vec<Candidate> {
    Vec::new()
}

#[cfg(unix)]
async fn open(candidate: &Candidate) -> std::io::Result<Box<dyn Stream>> {
    Ok(Box::new(tokio::net::UnixStream::connect(candidate).await?))
}

#[cfg(windows)]
async fn open(candidate: &Candidate) -> std::io::Result<Box<dyn Stream>> {
    use tokio::net::windows::named_pipe::ClientOptions;
    Ok(Box::new(ClientOptions::new().open(candidate)?))
}

#[cfg(not(any(unix, windows)))]
async fn open(_candidate: &Candidate) -> std::io::Result<Box<dyn Stream>> {
    Err(std::io::ErrorKind::Unsupported.into())
}

#[cfg(test)]
static OVERRIDE_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

#[cfg(test)]
fn with_override<T>(value: impl AsRef<std::ffi::OsStr>, read: impl FnOnce() -> T) -> T {
    let _held = OVERRIDE_LOCK.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    std::env::set_var(PIPE_OVERRIDE, value);
    let result = read();
    std::env::remove_var(PIPE_OVERRIDE);
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejection_reads_error_events() {
        let ready = json!({ "cmd": "DISPATCH", "evt": "READY", "data": { "v": 1 } });
        assert_eq!(rejection(&ready), None);
        let error = json!({ "cmd": "SET_ACTIVITY", "evt": "ERROR", "data": { "code": 4000, "message": "bad" } });
        assert_eq!(rejection(&error).as_deref(), Some("bad"));
        assert_eq!(error_message(&json!({ "code": 4000, "message": "Invalid Client ID" })), "Invalid Client ID");
        assert_eq!(error_message(&json!({})), "Discord closed the connection");
    }

    #[test]
    fn the_override_comes_first() {
        let first = std::env::temp_dir().join("bunko-override-a");
        let second = std::env::temp_dir().join("bunko-override-b");
        let candidates = with_override(std::env::join_paths([&first, &second]).unwrap(), discord_ipc_paths);
        assert_eq!(candidates[..2], [first, second]);
        assert_eq!(with_override("", overrides), Vec::<Candidate>::new());
    }
}

#[cfg(all(test, unix))]
mod unix_tests {
    use super::*;
    use std::path::{Path, PathBuf};
    use tokio::net::{UnixListener, UnixStream};

    async fn write_frame(stream: &mut UnixStream, op: u32, body: Value) {
        stream.write_all(&encode(op, &body).unwrap()).await.unwrap();
    }

    async fn read_raw(stream: &mut UnixStream) -> (u32, Value) {
        let mut header = [0u8; 8];
        stream.read_exact(&mut header).await.unwrap();
        let op = u32::from_le_bytes(header[..4].try_into().unwrap());
        let len = u32::from_le_bytes(header[4..].try_into().unwrap()) as usize;
        let mut payload = vec![0u8; len];
        stream.read_exact(&mut payload).await.unwrap();
        (op, serde_json::from_slice(&payload).unwrap())
    }

    struct Scratch(PathBuf);

    impl Scratch {
        fn new(name: &str) -> Self {
            let dir = std::env::temp_dir().join(format!("bunko-ipc-{name}-{}", std::process::id()));
            let _ = std::fs::remove_dir_all(&dir);
            std::fs::create_dir_all(&dir).unwrap();
            Self(dir)
        }

        fn path(&self, name: &str) -> PathBuf {
            self.0.join(name)
        }
    }

    impl Drop for Scratch {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    enum Answer {
        Hangs,
        Closes,
        CloseFrame,
        Error,
        Ready,
    }

    fn fake_discord(path: &Path, answer: Answer) -> tokio::task::JoinHandle<Option<UnixStream>> {
        let listener = UnixListener::bind(path).unwrap();
        tokio::spawn(async move {
            let (mut stream, _) = listener.accept().await.unwrap();
            let (op, hello) = read_raw(&mut stream).await;
            assert_eq!((op, &hello["client_id"]), (OP_HANDSHAKE, &json!("42")));
            match answer {
                Answer::Hangs => return Some(stream),
                Answer::Closes => return None,
                Answer::CloseFrame => write_frame(&mut stream, OP_CLOSE, json!({ "code": 4000, "message": "Invalid Client ID" })).await,
                Answer::Error => {
                    write_frame(&mut stream, OP_FRAME, json!({ "evt": "ERROR", "data": { "message": "Not authenticated" } })).await
                }
                Answer::Ready => write_frame(&mut stream, OP_FRAME, json!({ "cmd": "DISPATCH", "evt": "READY" })).await,
            }
            Some(stream)
        })
    }

    #[test]
    fn socket_dirs_cover_flatpak_and_snap_clients() {
        let rt = Scratch::new("rt");
        for dir in ["app/dev.vencord.Vesktop", "app/com.discordapp.Discord", ".flatpak/com.discordapp.Discord/xdg-run", "snap.discord-canary", "unrelated"] {
            std::fs::create_dir_all(rt.path(dir)).unwrap();
        }
        std::fs::write(rt.path("snap.discord-file"), b"").unwrap();
        let dirs = socket_dirs(&rt.0);
        assert_eq!(dirs[0], rt.0);
        for want in ["app/com.discordapp.Discord", "app/dev.vencord.Vesktop", ".flatpak/com.discordapp.Discord/xdg-run", "snap.discord-canary"] {
            assert!(dirs.contains(&rt.path(want)), "{want} missing from {dirs:?}");
        }
        assert!(!dirs.contains(&rt.path("unrelated")));
        assert!(!dirs.contains(&rt.path("snap.discord-file")));
        assert_eq!(dirs.len(), 5);
    }

    #[tokio::test]
    async fn only_sockets_are_candidates() {
        let dir = Scratch::new("kinds");
        let _listener = UnixListener::bind(dir.path("discord-ipc-0")).unwrap();
        std::fs::write(dir.path("discord-ipc-1"), b"").unwrap();
        assert!(is_socket(&dir.path("discord-ipc-0")));
        assert!(!is_socket(&dir.path("discord-ipc-1")));
        assert!(!is_socket(&dir.path("discord-ipc-2")));
    }

    #[tokio::test]
    async fn a_failing_candidate_is_skipped() {
        let dir = Scratch::new("skip");
        let closes = fake_discord(&dir.path("closes"), Answer::Closes);
        let refuses = fake_discord(&dir.path("refuses"), Answer::CloseFrame);
        let errors = fake_discord(&dir.path("errors"), Answer::Error);
        let ready = fake_discord(&dir.path("ready"), Answer::Ready);
        std::fs::write(dir.path("not-a-socket"), b"").unwrap();
        let candidates = ["missing", "not-a-socket", "closes", "refuses", "errors", "ready"].map(|n| dir.path(n)).to_vec();
        let ipc = DiscordIpc::connect_any(candidates, "42").await.unwrap();
        for server in [closes, refuses, errors] {
            server.await.unwrap();
        }
        assert!(ready.await.unwrap().is_some());
        drop(ipc);
    }

    #[tokio::test]
    async fn the_last_failure_is_reported() {
        let dir = Scratch::new("fail");
        assert_eq!(DiscordIpc::connect_any(vec![], "42").await.err().unwrap().to_string(), closed("Discord isn't running").to_string());
        let missing = DiscordIpc::connect_any(vec![dir.path("missing")], "42").await.err().unwrap();
        assert!(missing.to_string().contains("isn't running"), "{missing}");
        let refuses = fake_discord(&dir.path("refuses"), Answer::CloseFrame);
        let err = DiscordIpc::connect_any(vec![dir.path("refuses"), dir.path("missing")], "42").await.err().unwrap();
        assert!(err.to_string().contains("Invalid Client ID"), "{err}");
        refuses.await.unwrap();
        let closes = fake_discord(&dir.path("closes"), Answer::Closes);
        assert!(DiscordIpc::connect_any(vec![dir.path("closes")], "42").await.is_err());
        closes.await.unwrap();
    }

    #[tokio::test(start_paused = true)]
    async fn a_silent_candidate_times_out_and_the_next_is_tried() {
        let dir = Scratch::new("silent");
        let hangs = fake_discord(&dir.path("hangs"), Answer::Hangs);
        let ready = fake_discord(&dir.path("ready"), Answer::Ready);
        let ipc = DiscordIpc::connect_any(vec![dir.path("hangs"), dir.path("ready")], "42").await;
        assert!(ipc.is_ok());
        hangs.await.unwrap();
        ready.await.unwrap();
    }

    #[tokio::test]
    async fn a_close_frame_or_a_closed_socket_ends_the_session() {
        let dir = Scratch::new("close");
        let server = fake_discord(&dir.path("s"), Answer::Ready);
        let mut ipc = DiscordIpc::connect_any(vec![dir.path("s")], "42").await.unwrap();
        let mut stream = server.await.unwrap().unwrap();
        write_frame(&mut stream, OP_FRAME, json!({ "evt": "ACTIVITY_JOIN" })).await;
        assert_eq!(ipc.next().await.unwrap()["evt"], "ACTIVITY_JOIN");
        write_frame(&mut stream, OP_CLOSE, json!({ "code": 1000, "message": "bye" })).await;
        assert_eq!(ipc.next().await.err().unwrap().to_string(), closed("bye").to_string());

        let server = fake_discord(&dir.path("t"), Answer::Ready);
        let mut ipc = DiscordIpc::connect_any(vec![dir.path("t")], "42").await.unwrap();
        drop(server.await.unwrap());
        assert!(ipc.next().await.is_err());
    }

    #[tokio::test]
    async fn a_fake_discord_is_found_through_the_override() {
        let dir = Scratch::new("override");
        let refuses = fake_discord(&dir.path("refuses"), Answer::CloseFrame);
        let ready = fake_discord(&dir.path("ready"), Answer::Ready);
        let candidates = with_override(std::env::join_paths([dir.path("refuses"), dir.path("ready")]).unwrap(), overrides);
        assert!(DiscordIpc::connect_any(candidates, "42").await.is_ok());
        refuses.await.unwrap();
        ready.await.unwrap();
    }

    #[tokio::test]
    async fn handshake_ping_and_activity() {
        let dir = Scratch::new("activity");
        let path = dir.path("discord-ipc-0");
        let listener = UnixListener::bind(&path).unwrap();
        let server = tokio::spawn(async move {
            let (mut stream, _) = listener.accept().await.unwrap();
            let (op, hello) = read_raw(&mut stream).await;
            assert_eq!(op, OP_HANDSHAKE);
            assert_eq!(hello["client_id"], "42");
            write_frame(&mut stream, OP_FRAME, json!({ "cmd": "DISPATCH", "evt": "READY" })).await;
            write_frame(&mut stream, OP_PING, json!({ "p": 1 })).await;
            let (op, command) = read_raw(&mut stream).await;
            assert_eq!(op, OP_FRAME);
            assert_eq!(command["cmd"], "SET_ACTIVITY");
            assert_eq!(command["args"]["activity"]["details"], "Iron Petal");
            assert_eq!(read_raw(&mut stream).await, (OP_PONG, json!({ "p": 1 })));
            write_frame(&mut stream, OP_FRAME, json!({ "cmd": "SET_ACTIVITY", "nonce": command["nonce"], "data": {} })).await;
            let (_, clear) = read_raw(&mut stream).await;
            assert_eq!(clear["args"]["activity"], Value::Null);
            write_frame(&mut stream, OP_FRAME, json!({ "evt": "ERROR", "nonce": clear["nonce"], "data": { "message": "nope" } })).await;
        });
        let mut ipc = DiscordIpc::connect_any(vec![path], "42").await.unwrap();
        ipc.set_activity(Some(&json!({ "details": "Iron Petal" }))).await.unwrap();
        let err = ipc.set_activity::<Value>(None).await.unwrap_err();
        assert!(err.to_string().contains("nope"), "{err}");
        server.await.unwrap();
    }
}

#[cfg(all(test, windows))]
mod windows_tests {
    use super::*;
    use tokio::net::windows::named_pipe::ServerOptions;

    #[tokio::test]
    async fn a_named_pipe_is_found_through_the_override() {
        let missing = format!(r"\\.\pipe\bunko-desktop-missing-{}", std::process::id());
        let name = format!(r"\\.\pipe\bunko-desktop-test-{}", std::process::id());
        let mut pipe = ServerOptions::new().first_pipe_instance(true).create(&name).unwrap();
        let server = tokio::spawn(async move {
            pipe.connect().await.unwrap();
            let mut header = [0u8; 8];
            pipe.read_exact(&mut header).await.unwrap();
            let len = u32::from_le_bytes(header[4..].try_into().unwrap()) as usize;
            let mut payload = vec![0u8; len];
            pipe.read_exact(&mut payload).await.unwrap();
            let hello: Value = serde_json::from_slice(&payload).unwrap();
            assert_eq!(hello["client_id"], "42");
            pipe.write_all(&encode(OP_FRAME, &json!({ "cmd": "DISPATCH", "evt": "READY" })).unwrap()).await.unwrap();
            pipe
        });
        let candidates = with_override(format!("{missing};{name}"), overrides);
        assert_eq!(candidates.len(), 2);
        let ipc = DiscordIpc::connect_any(candidates, "42").await;
        assert!(ipc.is_ok(), "{:?}", ipc.err());
        drop(server.await.unwrap());
    }
}
