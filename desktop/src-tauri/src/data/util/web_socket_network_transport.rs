use std::fmt::Write;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::time::Duration;

use bytes::Bytes;
use futures_util::{SinkExt, StreamExt};
use reqwest::header::{HeaderValue, CONNECTION, SEC_WEBSOCKET_ACCEPT, SEC_WEBSOCKET_KEY, SEC_WEBSOCKET_PROTOCOL, SEC_WEBSOCKET_VERSION, UPGRADE};
use reqwest::StatusCode;
use serde::{Deserialize, Serialize};
use serde_json::value::RawValue;
use serde_json::Value;
use tokio::sync::mpsc;
use tokio_tungstenite::tungstenite::handshake::client::generate_key;
use tokio_tungstenite::tungstenite::handshake::derive_accept_key;
use tokio_tungstenite::tungstenite::protocol::Role;
use tokio_tungstenite::tungstenite::Message;
use tokio_tungstenite::WebSocketStream;

use super::apollo_errors::{ApolloException, ApolloResponse};
use super::apollo_utils::ENDPOINT;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::http_client::{Call, Header, Http};
use crate::error::{AppError, AppResult};

const PROTOCOL: &str = "graphql-transport-ws";
const PING_INTERVAL: Duration = Duration::from_secs(15);
const SILENCE_LIMIT: Duration = Duration::from_secs(45);
const ACK_TIMEOUT: Duration = Duration::from_secs(10);
const BUFFER: usize = 64;

type Socket = WebSocketStream<reqwest::Upgraded>;

#[derive(Debug, Clone)]
pub struct SubscriptionRequest {
    pub operation_name: &'static str,
    pub payload: Arc<RawValue>,
    pub headers: Vec<Header>,
    pub connection_payload: Option<Value>,
}

pub struct WebSocketNetworkTransport {
    http: Arc<Http>,
}

impl WebSocketNetworkTransport {
    pub fn new(http: Arc<Http>) -> Self {
        Self { http }
    }

    pub async fn open(&self, request: SubscriptionRequest) -> AppResult<mpsc::Receiver<ApolloResponse>> {
        let socket = self.connect(&request.headers).await?;
        let (tx, rx) = mpsc::channel(BUFFER);
        tauri::async_runtime::spawn(GraphQlWsProtocol::run(socket, request, tx));
        Ok(rx)
    }

    async fn connect(&self, headers: &[Header]) -> AppResult<Socket> {
        let key = generate_key();
        let mut all = headers.to_vec();
        all.extend([
            (CONNECTION, HeaderValue::from_static("Upgrade")),
            (UPGRADE, HeaderValue::from_static("websocket")),
            (SEC_WEBSOCKET_VERSION, HeaderValue::from_static("13")),
            (SEC_WEBSOCKET_PROTOCOL, HeaderValue::from_static(PROTOCOL)),
            (SEC_WEBSOCKET_KEY, HeaderValue::from_str(&key).map_err(|e| AppError::Platform(e.to_string()))?),
        ]);
        let response = self.http.execute_once(&Call::get(ENDPOINT), &all).await?;
        match response.status() {
            StatusCode::SWITCHING_PROTOCOLS => {}
            status @ (StatusCode::UNAUTHORIZED | StatusCode::FORBIDDEN) => {
                return Err(AppError::connection(ConnectionError::Unauthorized, format!("The server answered {status}")));
            }
            status => {
                return Err(AppError::connection(
                    ConnectionError::NotSuwayomi,
                    format!("The server refused the live connection ({status})"),
                ));
            }
        }
        let accepted = response.headers().get(SEC_WEBSOCKET_ACCEPT).and_then(|v| v.to_str().ok());
        if accepted != Some(derive_accept_key(key.as_bytes()).as_str()) {
            return Err(AppError::connection(ConnectionError::NotSuwayomi, "The server answered the live connection wrongly"));
        }
        let upgraded = response.upgrade().await?;
        Ok(WebSocketStream::from_raw_socket(upgraded, Role::Client, None).await)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
enum MessageType {
    ConnectionInit,
    ConnectionAck,
    Ping,
    Pong,
    Subscribe,
    Next,
    Error,
    Complete,
    #[serde(other, skip_serializing)]
    Unknown,
}

#[derive(Deserialize)]
struct Incoming<'a> {
    #[serde(rename = "type")]
    kind: MessageType,
    #[serde(borrow)]
    payload: Option<&'a RawValue>,
}

#[derive(Deserialize)]
struct ExecutionResult<'a> {
    #[serde(borrow)]
    data: Option<&'a RawValue>,
    #[serde(default)]
    errors: Vec<GraphQlError>,
}

#[derive(Serialize)]
struct Outgoing<'a, P: Serialize + ?Sized> {
    #[serde(skip_serializing_if = "Option::is_none")]
    id: Option<&'a str>,
    #[serde(rename = "type")]
    kind: MessageType,
    #[serde(skip_serializing_if = "Option::is_none")]
    payload: Option<&'a P>,
}

impl Outgoing<'_, ()> {
    fn bare(kind: MessageType) -> Self {
        Self { id: None, kind, payload: None }
    }

    fn subscription(id: &str, kind: MessageType) -> Outgoing<'_, ()> {
        Outgoing { id: Some(id), kind, payload: None }
    }
}

fn operation_id() -> String {
    static NEXT: AtomicU64 = AtomicU64::new(1);
    let mut bytes = [0u8; 16];
    match getrandom::fill(&mut bytes) {
        Ok(()) => bytes.iter().fold(String::with_capacity(32), |mut id, byte| {
            let _ = write!(id, "{byte:02x}");
            id
        }),
        Err(_) => format!("{}-{}", std::process::id(), NEXT.fetch_add(1, Ordering::Relaxed)),
    }
}

#[derive(Deserialize)]
struct GraphQlError {
    message: String,
}

struct GraphQlWsProtocol;

impl GraphQlWsProtocol {
    async fn run(mut socket: Socket, request: SubscriptionRequest, tx: mpsc::Sender<ApolloResponse>) {
        if let Err(exception) = Self::session(&mut socket, &operation_id(), &request, &tx).await {
            tracing::debug!("{} ended: {}", request.operation_name, exception.message());
            let _ = tx.send(ApolloResponse::failed(exception)).await;
        }
        let _ = socket.close(None).await;
    }

    async fn session(socket: &mut Socket, id: &str, request: &SubscriptionRequest, tx: &mpsc::Sender<ApolloResponse>) -> Result<(), ApolloException> {
        let init = Outgoing { id: None, kind: MessageType::ConnectionInit, payload: request.connection_payload.as_ref() };
        send(socket, &init).await?;
        tokio::time::timeout(ACK_TIMEOUT, Self::acknowledged(socket))
            .await
            .map_err(|_| network(ConnectionError::Timeout, "The server did not accept the live connection in time"))??;
        send(socket, &Outgoing { id: Some(id), kind: MessageType::Subscribe, payload: Some(&*request.payload) }).await?;
        let mut ping = tokio::time::interval_at(tokio::time::Instant::now() + PING_INTERVAL, PING_INTERVAL);
        let mut heard = tokio::time::Instant::now();
        loop {
            tokio::select! {
                () = tx.closed() => {
                    let _ = send(socket, &Outgoing::subscription(id, MessageType::Complete)).await;
                    return Ok(());
                }
                _ = ping.tick() => send(socket, &Outgoing::bare(MessageType::Ping)).await?,
                () = tokio::time::sleep_until(heard + SILENCE_LIMIT) => {
                    return Err(network(ConnectionError::Unreachable, "The live connection went silent"));
                }
                message = socket.next() => {
                    let frame = Self::frame(message)?;
                    heard = tokio::time::Instant::now();
                    let Some(frame) = frame else { continue };
                    let Ok(incoming) = serde_json::from_slice::<Incoming>(&frame) else { continue };
                    match incoming.kind {
                        MessageType::Next => {
                            let response = execution_result(incoming.payload);
                            if tx.send(response).await.is_err() {
                                return Ok(());
                            }
                        }
                        MessageType::Error => {
                            let errors = graphql_errors(incoming.payload);
                            let _ = tx.send(ApolloResponse { data: None, errors, exception: None }).await;
                            return Ok(());
                        }
                        MessageType::Complete => return Ok(()),
                        MessageType::Ping => send(socket, &Outgoing::bare(MessageType::Pong)).await?,
                        _ => {}
                    }
                    heard = tokio::time::Instant::now();
                }
            }
        }
    }

    async fn acknowledged(socket: &mut Socket) -> Result<(), ApolloException> {
        loop {
            let Some(frame) = Self::frame(socket.next().await)? else { continue };
            let Ok(incoming) = serde_json::from_slice::<Incoming>(&frame) else { continue };
            match incoming.kind {
                MessageType::ConnectionAck => return Ok(()),
                MessageType::Ping => send(socket, &Outgoing::bare(MessageType::Pong)).await?,
                _ => {}
            }
        }
    }

    fn frame(message: Option<Result<Message, tokio_tungstenite::tungstenite::Error>>) -> Result<Option<Bytes>, ApolloException> {
        match message {
            None => Err(network(ConnectionError::Unreachable, "The server closed the live connection")),
            Some(Err(err)) => Err(network(ConnectionError::Unreachable, &format!("The live connection failed: {err}"))),
            Some(Ok(Message::Close(frame))) => Err(match frame {
                Some(frame) => ApolloException::WebSocketClosed(u16::from(frame.code), frame.reason.to_string()),
                None => network(ConnectionError::Unreachable, "The server closed the live connection"),
            }),
            Some(Ok(Message::Text(text))) => Ok(Some(Bytes::from(text))),
            Some(Ok(Message::Binary(bytes))) => Ok(Some(bytes)),
            Some(Ok(_)) => Ok(None),
        }
    }
}

async fn send<P: Serialize + ?Sized>(socket: &mut Socket, message: &Outgoing<'_, P>) -> Result<(), ApolloException> {
    let text = serde_json::to_string(message).map_err(|err| ApolloException::Other(AppError::from(err)))?;
    socket
        .send(Message::text(text))
        .await
        .map_err(|err| network(ConnectionError::Unreachable, &format!("The live connection failed: {err}")))
}

fn network(kind: ConnectionError, detail: &str) -> ApolloException {
    ApolloException::Network(AppError::connection(kind, detail))
}

fn execution_result(payload: Option<&RawValue>) -> ApolloResponse {
    match payload.map(|payload| serde_json::from_str::<ExecutionResult>(payload.get())) {
        Some(Ok(result)) => ApolloResponse {
            data: result.data.map(RawValue::to_owned),
            errors: result.errors.into_iter().map(|e| e.message).collect(),
            exception: None,
        },
        _ => ApolloResponse::failed(ApolloException::Other(AppError::connection(
            ConnectionError::NotSuwayomi,
            "Not a GraphQL answer",
        ))),
    }
}

fn graphql_errors(payload: Option<&RawValue>) -> Vec<String> {
    let errors = payload.and_then(|p| serde_json::from_str::<Vec<GraphQlError>>(p.get()).ok()).unwrap_or_default();
    match errors.is_empty() {
        true => vec!["The server ended the subscription with an error".to_owned()],
        false => errors.into_iter().map(|e| e.message).collect(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn incoming(text: &str) -> Incoming<'_> {
        serde_json::from_str(text).unwrap()
    }

    #[test]
    fn next_payloads_carry_data_and_errors() {
        let frame = incoming(r#"{"id":"1","type":"next","payload":{"data":{"a":1},"errors":[{"message":"partial"}]}}"#);
        assert_eq!(frame.kind, MessageType::Next);
        let response = execution_result(frame.payload);
        assert_eq!(response.data.as_deref().map(RawValue::get), Some(r#"{"a":1}"#));
        assert_eq!(response.errors, vec!["partial".to_owned()]);
        assert!(response.exception.is_none());
        assert!(execution_result(None).exception.is_some());
        let escaped = incoming(r#"{"type":"n\u0065xt","payload":{"data":null}}"#);
        assert_eq!(escaped.kind, MessageType::Next);
        assert!(execution_result(escaped.payload).data.is_none());
        assert_eq!(incoming(r#"{"type":"something_new"}"#).kind, MessageType::Unknown);
    }

    #[test]
    fn error_payloads_always_name_an_error() {
        let frame = incoming(r#"{"id":"1","type":"error","payload":[{"message":"Unauthorized"}]}"#);
        assert_eq!(graphql_errors(frame.payload), vec!["Unauthorized".to_owned()]);
        assert_eq!(graphql_errors(None).len(), 1);
    }

    #[test]
    fn outgoing_messages_have_the_protocol_shape() {
        fn text<P: Serialize + ?Sized>(message: &Outgoing<'_, P>) -> String {
            serde_json::to_string(message).unwrap()
        }
        assert_eq!(text(&Outgoing::bare(MessageType::Ping)), r#"{"type":"ping"}"#);
        assert_eq!(text(&Outgoing::subscription("1", MessageType::Complete)), r#"{"id":"1","type":"complete"}"#);
        let payload = RawValue::from_string(r#"{"query":"subscription X { a }"}"#.to_owned()).unwrap();
        let subscribe = Outgoing { id: Some("1"), kind: MessageType::Subscribe, payload: Some(&*payload) };
        assert_eq!(text(&subscribe), r#"{"id":"1","type":"subscribe","payload":{"query":"subscription X { a }"}}"#);
        let init = serde_json::json!({ "Authorization": "t" });
        assert_eq!(text(&Outgoing { id: None, kind: MessageType::ConnectionInit, payload: Some(&init) }), r#"{"type":"connection_init","payload":{"Authorization":"t"}}"#);
    }

    #[test]
    fn every_session_subscribes_under_its_own_id() {
        let (a, b) = (operation_id(), operation_id());
        assert_ne!(a, b);
        assert_eq!(a.len(), 32);
        assert!(a.bytes().all(|byte| byte.is_ascii_hexdigit()));
    }
}
