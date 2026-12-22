use std::error::Error;

use super::host_lookup::HostNotFound;
use crate::core::text_enum;
use crate::error::error_chain;

text_enum! {
    pub enum ConnectionError {
        Unauthorized = "Unauthorized",
        HostNotFound = "HostNotFound",
        Unreachable = "Unreachable",
        Timeout = "Timeout",
        Tls = "Tls",
        NotSuwayomi = "NotSuwayomi",
    }
}

impl ConnectionError {
    pub fn is_network(self) -> bool {
        matches!(self, Self::HostNotFound | Self::Unreachable | Self::Timeout | Self::Tls)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Classified {
    pub kind: Option<ConnectionError>,
    pub connect_timeout: bool,
}

pub fn classify(err: &reqwest::Error) -> Classified {
    let status = err.status().map(|s| s.as_u16());
    let kind = if matches!(status, Some(401 | 403)) {
        Some(ConnectionError::Unauthorized)
    } else if status == Some(404) {
        Some(ConnectionError::NotSuwayomi)
    } else if caused_by::<HostNotFound>(err) {
        Some(ConnectionError::HostNotFound)
    } else if caused_by::<rustls::Error>(err) {
        Some(ConnectionError::Tls)
    } else if err.is_connect() {
        Some(ConnectionError::Unreachable)
    } else if err.is_timeout() {
        Some(ConnectionError::Timeout)
    } else if (err.is_request() || err.is_body() || err.is_decode()) && caused_by::<std::io::Error>(err) {
        Some(ConnectionError::Unreachable)
    } else {
        None
    };
    Classified { kind, connect_timeout: err.is_connect() && err.is_timeout() }
}

pub fn describe(err: &reqwest::Error, classified: Classified) -> String {
    if classified.connect_timeout {
        format!("Connecting timed out: {}", error_chain(err))
    } else {
        error_chain(err)
    }
}

fn caused_by<E: Error + 'static>(err: &(dyn Error + 'static)) -> bool {
    let mut next = Some(err);
    while let Some(current) = next {
        if current.is::<E>() {
            return true;
        }
        if let Some(inner) = current.downcast_ref::<std::io::Error>().and_then(std::io::Error::get_ref) {
            if caused_by::<E>(inner) {
                return true;
            }
        }
        next = current.source();
    }
    false
}

pub fn looks_unauthorized(text: &str) -> bool {
    let lower = text.to_ascii_lowercase();
    ["unauthorized", "unauthenticated"].iter().any(|n| lower.contains(n))
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::time::Duration;

    use tokio::io::AsyncWriteExt;
    use tokio::net::TcpListener;

    use super::{classify, Classified, ConnectionError};
    use crate::domain::server::host_lookup::SystemResolver;
    use crate::error::AppError;

    fn client(connect: Duration, total: Duration) -> reqwest::Client {
        reqwest::Client::builder()
            .dns_resolver(Arc::new(SystemResolver))
            .connect_timeout(connect)
            .timeout(total)
            .no_proxy()
            .build()
            .unwrap()
    }

    async fn failure(url: &str) -> reqwest::Error {
        let response = client(Duration::from_millis(300), Duration::from_secs(2)).get(url).send().await;
        match response {
            Ok(response) => response.error_for_status().unwrap_err(),
            Err(err) => err,
        }
    }

    async fn answering(reply: &'static [u8]) -> u16 {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let port = listener.local_addr().unwrap().port();
        tokio::spawn(async move {
            while let Ok((mut stream, _)) = listener.accept().await {
                tokio::spawn(async move {
                    let mut buffer = [0u8; 1024];
                    let _ = tokio::io::AsyncReadExt::read(&mut stream, &mut buffer).await;
                    if !reply.is_empty() {
                        let _ = stream.write_all(reply).await;
                        let _ = stream.shutdown().await;
                    } else {
                        tokio::time::sleep(Duration::from_secs(10)).await;
                    }
                });
            }
        });
        port
    }

    fn is(kind: ConnectionError, connect_timeout: bool) -> Classified {
        Classified { kind: Some(kind), connect_timeout }
    }

    #[tokio::test]
    async fn a_closed_port_is_unreachable() {
        let port = TcpListener::bind("127.0.0.1:0").await.unwrap().local_addr().unwrap().port();
        let err = failure(&format!("http://127.0.0.1:{port}/")).await;
        assert_eq!(classify(&err), is(ConnectionError::Unreachable, false));
    }

    #[tokio::test]
    async fn an_unknown_name_is_host_not_found() {
        let err = failure("http://bunko-test-host.invalid/").await;
        assert_eq!(classify(&err), is(ConnectionError::HostNotFound, false));
    }

    #[tokio::test]
    async fn a_plain_answer_to_https_is_tls() {
        let port = answering(b"HTTP/1.1 200 OK\r\ncontent-length: 0\r\n\r\n").await;
        let err = failure(&format!("https://127.0.0.1:{port}/")).await;
        assert_eq!(classify(&err), is(ConnectionError::Tls, false));
    }

    #[tokio::test]
    async fn statuses_name_the_kind() {
        let port = answering(b"HTTP/1.1 401 Unauthorized\r\ncontent-length: 0\r\n\r\n").await;
        assert_eq!(classify(&failure(&format!("http://127.0.0.1:{port}/")).await), is(ConnectionError::Unauthorized, false));
        let port = answering(b"HTTP/1.1 404 Not Found\r\ncontent-length: 0\r\n\r\n").await;
        assert_eq!(classify(&failure(&format!("http://127.0.0.1:{port}/")).await), is(ConnectionError::NotSuwayomi, false));
        let port = answering(b"HTTP/1.1 500 Internal Server Error\r\ncontent-length: 0\r\n\r\n").await;
        assert_eq!(classify(&failure(&format!("http://127.0.0.1:{port}/")).await), Classified { kind: None, connect_timeout: false });
    }

    #[tokio::test]
    async fn a_silent_server_is_a_timeout() {
        let port = answering(b"").await;
        let err = client(Duration::from_secs(1), Duration::from_millis(200)).get(format!("http://127.0.0.1:{port}/")).send().await.unwrap_err();
        assert_eq!(classify(&err), is(ConnectionError::Timeout, false));
    }

    #[cfg(target_os = "linux")]
    #[tokio::test]
    async fn a_full_backlog_is_a_connect_timeout() {
        use tokio::net::{TcpSocket, TcpStream};

        let socket = TcpSocket::new_v4().unwrap();
        socket.bind("127.0.0.1:0".parse().unwrap()).unwrap();
        let address = socket.local_addr().unwrap();
        let _listener = socket.listen(0).unwrap();
        let mut queued = Vec::new();
        for _ in 0..4 {
            if let Ok(Ok(stream)) = tokio::time::timeout(Duration::from_millis(100), TcpStream::connect(address)).await {
                queued.push(stream);
            }
        }
        let err = client(Duration::from_millis(150), Duration::from_secs(2)).get(format!("http://{address}/")).send().await.unwrap_err();
        let classified = classify(&err);
        assert_eq!(classified, is(ConnectionError::Unreachable, true));
        assert!(AppError::from(err).is_connect_timeout());
    }

    #[test]
    fn the_wire_spelling_is_kotlins() {
        assert_eq!(ConnectionError::ALL.map(ConnectionError::as_str), ["Unauthorized", "HostNotFound", "Unreachable", "Timeout", "Tls", "NotSuwayomi"]);
        assert!(!AppError::connection(ConnectionError::Unreachable, "x").is_connect_timeout());
    }

    #[tokio::test]
    async fn a_body_that_breaks_off_is_unreachable() {
        for reply in [&b"HTTP/1.1 200 OK\r\ncontent-length: 100\r\n\r\nshort"[..], b"HTTP/1.1 200 OK\r\ntransfer-encoding: chunked\r\n\r\n5\r\nshort\r\n"] {
            let port = answering(reply).await;
            let response = client(Duration::from_secs(1), Duration::from_secs(2)).get(format!("http://127.0.0.1:{port}/")).send().await.unwrap();
            let err = response.bytes().await.unwrap_err();
            assert_eq!(classify(&err), is(ConnectionError::Unreachable, false));
            assert!(AppError::from(err).is_network());
        }
    }

    #[tokio::test]
    async fn a_silent_body_is_still_a_timeout() {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let port = listener.local_addr().unwrap().port();
        tokio::spawn(async move {
            while let Ok((mut stream, _)) = listener.accept().await {
                let mut buffer = [0u8; 1024];
                let _ = tokio::io::AsyncReadExt::read(&mut stream, &mut buffer).await;
                let _ = stream.write_all(b"HTTP/1.1 200 OK\r\ncontent-length: 100\r\n\r\nshort").await;
                tokio::time::sleep(Duration::from_secs(10)).await;
            }
        });
        let response = client(Duration::from_secs(1), Duration::from_millis(300)).get(format!("http://127.0.0.1:{port}/")).send().await.unwrap();
        let err = response.bytes().await.unwrap_err();
        assert_eq!(classify(&err), is(ConnectionError::Timeout, false));
    }

    #[cfg(target_os = "linux")]
    #[tokio::test]
    async fn a_reset_request_is_unreachable() {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let port = listener.local_addr().unwrap().port();
        tokio::spawn(async move {
            while let Ok((mut stream, _)) = listener.accept().await {
                let mut first = [0u8; 1];
                let _ = tokio::io::AsyncReadExt::read(&mut stream, &mut first).await;
            }
        });
        let err = failure(&format!("http://127.0.0.1:{port}/")).await;
        assert_eq!(classify(&err), is(ConnectionError::Unreachable, false));
    }

    #[tokio::test]
    async fn an_answer_that_is_not_http_names_no_kind() {
        let port = answering(b"garbage\r\n\r\n").await;
        let err = failure(&format!("http://127.0.0.1:{port}/")).await;
        assert_eq!(classify(&err), Classified { kind: None, connect_timeout: false });
    }
}
