use std::error::Error;
use std::future::Future;
use std::io;
use std::sync::Arc;
use std::time::Duration;

use bytes::Bytes;
use futures_util::stream;
use tokio::sync::Notify;
use tokio::time::timeout;
use tokio_tungstenite::tungstenite::http::Response;

use super::connection_error::ConnectionError;
use crate::error::{AppError, AppResult};

const CHUNK: usize = 8 * 1024;

pub struct StallGuard {
    limit: Duration,
    moved: Arc<Notify>,
}

impl StallGuard {
    pub fn new(limit: Duration) -> Self {
        Self { limit, moved: Arc::default() }
    }

    pub fn body(&self, parts: &Arc<[Bytes]>) -> reqwest::Body {
        self.moved.notify_one();
        let moved = Arc::clone(&self.moved);
        reqwest::Body::wrap_stream(stream::iter(chunks(parts).map(move |chunk| {
            moved.notify_one();
            Ok::<_, io::Error>(chunk)
        })))
    }

    pub async fn watch<T>(&self, work: impl Future<Output = AppResult<T>>) -> AppResult<T> {
        tokio::select! {
            biased;
            done = work => done,
            () = self.stalled() => Err(AppError::connection(
                ConnectionError::Timeout,
                format!("The server took nothing and answered nothing for {:?}", self.limit),
            )),
        }
    }

    pub fn answer(&self, response: reqwest::Response) -> reqwest::Response {
        let limit = self.limit;
        let (head, body) = Response::<reqwest::Body>::from(response).into_parts();
        let chunks = stream::try_unfold(reqwest::Response::from(Response::new(body)), move |mut body| async move {
            let chunk = timeout(limit, body.chunk()).await.map_err(io::Error::from)??;
            Ok::<_, Box<dyn Error + Send + Sync>>(chunk.map(|chunk| (chunk, body)))
        });
        Response::from_parts(head, reqwest::Body::wrap_stream(chunks)).into()
    }

    async fn stalled(&self) {
        while timeout(self.limit, self.moved.notified()).await.is_ok() {}
    }
}

fn chunks(parts: &Arc<[Bytes]>) -> impl Iterator<Item = Bytes> {
    let parts = Arc::clone(parts);
    (0..parts.len()).flat_map(move |index| {
        let part = parts[index].clone();
        (0..part.len()).step_by(CHUNK).map(move |start| part.slice(start..part.len().min(start + CHUNK)))
    })
}

#[cfg(test)]
mod tests {
    use std::future::pending;

    use futures_util::StreamExt;
    use reqwest::StatusCode;
    use tokio::time::{sleep, Instant};

    use super::*;

    const LIMIT: Duration = Duration::from_secs(45);
    const ALMOST: Duration = Duration::from_secs(44);
    const PATIENCE: Duration = Duration::from_secs(3600);

    #[test]
    fn parts_go_out_in_small_chunks_that_share_them() {
        let file = Bytes::from(vec![7u8; 2 * CHUNK + 1]);
        let parts: Arc<[Bytes]> = vec![Bytes::from_static(b"head"), Bytes::new(), file.clone(), Bytes::from_static(b"tail")].into();
        let sent: Vec<Bytes> = chunks(&parts).collect();
        assert_eq!(sent.iter().map(Bytes::len).collect::<Vec<_>>(), [4, CHUNK, CHUNK, 1, 4]);
        assert_eq!(sent.concat(), parts.concat());
        assert_eq!(sent[2].as_ptr(), file[CHUNK..].as_ptr());
    }

    #[tokio::test(start_paused = true)]
    async fn every_try_and_every_chunk_taken_start_the_limit_again() {
        let guard = StallGuard::new(LIMIT);
        let parts: Arc<[Bytes]> = vec![Bytes::from(vec![0u8; 3 * CHUNK])].into();
        let started = Instant::now();
        let sent = async {
            sleep(ALMOST).await;
            let mut taken = reqwest::Response::from(Response::new(guard.body(&parts)));
            for _ in 0..3 {
                sleep(ALMOST).await;
                assert_eq!(taken.chunk().await.unwrap().unwrap().len(), CHUNK);
            }
            pending::<AppResult<()>>().await
        };
        let err = timeout(PATIENCE, guard.watch(sent)).await.expect("never gave up").unwrap_err();
        assert_eq!(err.connection_error(), Some(ConnectionError::Timeout));
        assert_eq!(started.elapsed(), ALMOST * 4 + LIMIT);
    }

    #[tokio::test(start_paused = true)]
    async fn every_read_of_the_answer_starts_the_limit_again() {
        let body = stream::iter([ALMOST, ALMOST, ALMOST, PATIENCE]).then(|wait| async move {
            sleep(wait).await;
            Ok::<_, io::Error>(Bytes::from_static(b"x"))
        });
        let mut response = Response::new(reqwest::Body::wrap_stream(body));
        *response.status_mut() = StatusCode::ACCEPTED;
        let mut answer = StallGuard::new(LIMIT).answer(response.into());
        assert_eq!(answer.status(), StatusCode::ACCEPTED);
        for _ in 0..3 {
            assert_eq!(answer.chunk().await.unwrap().unwrap(), "x");
        }
        let stopped = Instant::now();
        let err = AppError::from(answer.chunk().await.unwrap_err());
        assert_eq!(err.connection_error(), Some(ConnectionError::Timeout));
        assert_eq!(stopped.elapsed(), LIMIT);
    }

    #[tokio::test]
    async fn an_answer_that_breaks_off_keeps_its_reason() {
        let body = stream::iter([Err::<Bytes, _>(io::Error::from(io::ErrorKind::ConnectionReset))]);
        let response = Response::new(reqwest::Body::wrap_stream(body));
        let mut answer = StallGuard::new(LIMIT).answer(response.into());
        let err = AppError::from(answer.chunk().await.unwrap_err());
        assert_eq!(err.connection_error(), Some(ConnectionError::Unreachable));
    }
}
