use std::any::TypeId;
use std::future::Future;
use std::pin::Pin;
use std::sync::Arc;

use bytes::Bytes;
use futures_util::stream;
use graphql_client::GraphQLQuery;
use serde::Deserialize;
use serde_json::value::RawValue;
use tokio::sync::mpsc;

use super::apollo_auth_interceptor::{is_auth_error, is_auth_failure, ApolloAuthInterceptor};
use super::apollo_errors::{ApolloException, ApolloResponse};
use super::web_socket_network_transport::{SubscriptionRequest, WebSocketNetworkTransport};
use crate::data::graphql::{CreateBackup, FetchChapterPages, FetchChapters};
use crate::core::flow::StreamFlow;
use crate::domain::server::model::auth::Auth;
use crate::core::budget::MAX_RESPONSE_BYTES;
use crate::domain::server::bounded_read::read_bytes_capped;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::http_client::{Call, Header, Http};
use crate::error::{AppError, AppResult};

pub const ENDPOINT: &str = "api/graphql";

fn is_replayable_mutation<Q: 'static>() -> bool {
    [TypeId::of::<FetchChapters>(), TypeId::of::<FetchChapterPages>()].contains(&TypeId::of::<Q>())
}

fn is_long_mutation<Q: 'static>() -> bool {
    TypeId::of::<Q>() == TypeId::of::<CreateBackup>()
}

pub type BoxFuture<'a, T> = Pin<Box<dyn Future<Output = T> + Send + 'a>>;

#[derive(Debug, Clone)]
pub struct ApolloRequest {
    pub operation_name: &'static str,
    pub body: Bytes,
    pub replayable: bool,
    pub is_long: bool,
    pub headers: Vec<Header>,
    pub upload: Option<Arc<ApolloUpload>>,
}

#[derive(Debug)]
pub struct ApolloUpload {
    pub variable: &'static str,
    pub file_name: String,
    pub content_type: &'static str,
    pub content: Bytes,
}

impl ApolloUpload {
    pub fn multipart(&self, operations: &Bytes) -> AppResult<(String, Vec<Bytes>)> {
        let boundary = multipart_boundary()?;
        let map = format!(r#"{{"0":["variables.{}"]}}"#, self.variable);
        let file_name = self.file_name.replace(['"', '\r', '\n'], "_");
        let head = |name: &str, extra: &str| {
            Bytes::from(format!("--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"{extra}\r\n"))
        };
        let json = "\r\nContent-Type: application/json\r\n";
        let parts = vec![
            head("operations", json),
            operations.clone(),
            Bytes::from_static(b"\r\n"),
            head("map", json),
            Bytes::from(map),
            Bytes::from_static(b"\r\n"),
            head("0", &format!("; filename=\"{file_name}\"\r\nContent-Type: {}\r\n", self.content_type)),
            self.content.clone(),
            Bytes::from(format!("\r\n--{boundary}--\r\n")),
        ];
        Ok((format!("multipart/form-data; boundary={boundary}"), parts))
    }
}

fn multipart_boundary() -> AppResult<String> {
    let mut bytes = [0u8; 16];
    getrandom::fill(&mut bytes).map_err(|err| AppError::Platform(format!("No randomness for the upload: {err}")))?;
    Ok(format!("bunko-{}", hex::encode(bytes)))
}

impl ApolloRequest {
    pub fn with_header(mut self, header: Header) -> Self {
        self.headers.retain(|(name, _)| *name != header.0);
        self.headers.push(header);
        self
    }
}

pub trait ApolloInterceptor: Send + Sync {
    fn intercept<'a>(&'a self, request: ApolloRequest, chain: ApolloInterceptorChain<'a>) -> BoxFuture<'a, ApolloResponse>;
}

#[derive(Clone, Copy)]
pub struct ApolloInterceptorChain<'a> {
    interceptors: &'a [Arc<dyn ApolloInterceptor>],
    transport: &'a HttpNetworkTransport,
}

impl<'a> ApolloInterceptorChain<'a> {
    pub fn proceed(self, request: ApolloRequest) -> BoxFuture<'a, ApolloResponse> {
        match self.interceptors.split_first() {
            Some((first, rest)) => first.intercept(request, Self { interceptors: rest, transport: self.transport }),
            None => Box::pin(self.transport.execute(request)),
        }
    }
}

struct HttpNetworkTransport {
    http: Arc<Http>,
}

#[derive(Deserialize)]
struct RawResponse {
    data: Option<Box<RawValue>>,
    errors: Option<Vec<RawError>>,
}

#[derive(Deserialize)]
struct RawError {
    message: String,
}

impl HttpNetworkTransport {
    async fn execute(&self, request: ApolloRequest) -> ApolloResponse {
        let call = match &request.upload {
            Some(upload) => match upload.multipart(&request.body) {
                Ok((content_type, parts)) => Call::post_parts(ENDPOINT, content_type, parts),
                Err(err) => return ApolloResponse::failed(ApolloException::Other(err)),
            },
            None if request.is_long => Call::post_parts(ENDPOINT, "application/json".to_owned(), vec![request.body]),
            None => Call::post_json(ENDPOINT, request.body),
        };
        let response = match self.http.execute(&call, &request.headers).await {
            Ok(response) => response,
            Err(err) => return ApolloResponse::failed(ApolloException::of(err)),
        };
        let status = response.status();
        if !status.is_success() {
            return ApolloResponse::failed(ApolloException::Http(status.as_u16()));
        }
        let bytes = match read_bytes_capped(response, MAX_RESPONSE_BYTES).await {
            Ok(bytes) => bytes,
            Err(err) => return ApolloResponse::failed(ApolloException::of(err)),
        };
        parse_response(&bytes)
    }
}

fn parse_response(bytes: &[u8]) -> ApolloResponse {
    match serde_json::from_slice::<RawResponse>(bytes) {
        Ok(raw) => ApolloResponse {
            data: raw.data,
            errors: raw.errors.unwrap_or_default().into_iter().map(|e| e.message).collect(),
            exception: None,
        },
        Err(err) => ApolloResponse::failed(ApolloException::Other(AppError::connection(
            ConnectionError::NotSuwayomi,
            format!("Not a GraphQL answer: {err}"),
        ))),
    }
}

pub struct ApolloClient {
    interceptors: Vec<Arc<dyn ApolloInterceptor>>,
    transport: HttpNetworkTransport,
    subscription_network_transport: Option<WebSocketNetworkTransport>,
    subscription_auth: Option<Arc<ApolloAuthInterceptor>>,
}

struct SubscriptionState {
    payload: Arc<RawValue>,
    responses: Option<mpsc::Receiver<ApolloResponse>>,
    credential: Option<(Auth, String)>,
    recovered: bool,
    ended: bool,
}

impl ApolloClient {
    pub fn builder(http: Arc<Http>) -> ApolloClientBuilder {
        ApolloClientBuilder { http, interceptors: Vec::new(), subscription_network_transport: None, subscription_auth: None }
    }

    pub fn subscription<Q: GraphQLQuery>(&self, variables: Q::Variables) -> StreamFlow<'_, Q::ResponseData>
    where
        Q::ResponseData: Send,
    {
        let body = Q::build_query(variables);
        let operation_name = body.operation_name;
        let payload = match serde_json::value::to_raw_value(&body) {
            Ok(payload) => Arc::from(payload),
            Err(err) => return Box::pin(stream::once(async move { Err(AppError::from(err)) })),
        };
        let state = SubscriptionState { payload, responses: None, credential: None, recovered: false, ended: false };
        Box::pin(stream::unfold(state, move |mut state| async move {
            if state.ended {
                return None;
            }
            let item = self.next_item::<Q::ResponseData>(operation_name, &mut state).await?;
            state.ended = item.is_err();
            Some((item, state))
        }))
    }

    async fn next_item<D: serde::de::DeserializeOwned>(&self, operation_name: &'static str, state: &mut SubscriptionState) -> Option<AppResult<D>> {
        loop {
            if state.responses.is_none() {
                match self.open_subscription(operation_name, state).await {
                    Ok(responses) => state.responses = Some(responses),
                    Err(err) if is_auth_error(&err) && self.recover_subscription(operation_name, state).await => continue,
                    Err(err) => return Some(Err(err)),
                }
            }
            let response = state.responses.as_mut()?.recv().await?;
            if is_auth_failure(&response) && self.recover_subscription(operation_name, state).await {
                state.responses = None;
                continue;
            }
            return Some(response.data_or_rejected::<D>());
        }
    }

    async fn open_subscription(&self, operation_name: &'static str, state: &mut SubscriptionState) -> AppResult<mpsc::Receiver<ApolloResponse>> {
        let payload = Arc::clone(&state.payload);
        let transport = self
            .subscription_network_transport
            .as_ref()
            .ok_or_else(|| AppError::Platform("This client has no subscription transport".to_owned()))?;
        let mut request = SubscriptionRequest { operation_name, payload, headers: Vec::new(), connection_payload: None };
        if let Some(auth) = &self.subscription_auth {
            let (with_auth, used, credential) = auth.with_subscription_auth(request);
            request = with_auth;
            state.credential = Some((used, credential));
        }
        transport.open(request).await
    }

    async fn recover_subscription(&self, operation_name: &str, state: &mut SubscriptionState) -> bool {
        let (Some(auth), Some((used, credential)), false) = (&self.subscription_auth, &state.credential, state.recovered) else {
            return false;
        };
        state.recovered = true;
        auth.recover_subscription(operation_name, *used, credential).await
    }

    pub async fn query<Q: GraphQLQuery + 'static>(&self, variables: Q::Variables) -> AppResult<Q::ResponseData> {
        self.execute::<Q>(variables, true).await
    }

    pub async fn mutation<Q: GraphQLQuery + 'static>(&self, variables: Q::Variables) -> AppResult<Q::ResponseData> {
        self.execute::<Q>(variables, false).await
    }

    pub async fn upload<Q: GraphQLQuery + 'static>(&self, variables: Q::Variables, upload: ApolloUpload) -> AppResult<Q::ResponseData> {
        let body = Q::build_query(variables);
        let request = ApolloRequest {
            operation_name: body.operation_name,
            body: Bytes::from(serde_json::to_vec(&body)?),
            replayable: false,
            is_long: true,
            headers: Vec::new(),
            upload: Some(Arc::new(upload)),
        };
        self.proceed::<Q>(request).await
    }

    async fn execute<Q: GraphQLQuery + 'static>(&self, variables: Q::Variables, is_query: bool) -> AppResult<Q::ResponseData> {
        let body = Q::build_query(variables);
        let request = ApolloRequest {
            operation_name: body.operation_name,
            body: Bytes::from(serde_json::to_vec(&body)?),
            replayable: is_query || is_replayable_mutation::<Q>(),
            is_long: is_long_mutation::<Q>(),
            headers: Vec::new(),
            upload: None,
        };
        self.proceed::<Q>(request).await
    }

    async fn proceed<Q: GraphQLQuery>(&self, request: ApolloRequest) -> AppResult<Q::ResponseData> {
        let chain = ApolloInterceptorChain { interceptors: &self.interceptors, transport: &self.transport };
        chain.proceed(request).await.data_or_rejected::<Q::ResponseData>()
    }
}

pub struct ApolloClientBuilder {
    http: Arc<Http>,
    interceptors: Vec<Arc<dyn ApolloInterceptor>>,
    subscription_network_transport: Option<WebSocketNetworkTransport>,
    subscription_auth: Option<Arc<ApolloAuthInterceptor>>,
}

impl ApolloClientBuilder {
    pub fn add_interceptor(mut self, interceptor: Arc<dyn ApolloInterceptor>) -> Self {
        self.interceptors.push(interceptor);
        self
    }

    pub fn subscription_network_transport(mut self, transport: WebSocketNetworkTransport, auth: Option<Arc<ApolloAuthInterceptor>>) -> Self {
        self.subscription_network_transport = Some(transport);
        self.subscription_auth = auth;
        self
    }

    pub fn build(self) -> ApolloClient {
        ApolloClient {
            interceptors: self.interceptors,
            transport: HttpNetworkTransport { http: self.http },
            subscription_network_transport: self.subscription_network_transport,
            subscription_auth: self.subscription_auth,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_fetch_mutations_are_replayed() {
        assert!(is_replayable_mutation::<FetchChapters>());
        assert!(is_replayable_mutation::<FetchChapterPages>());
        assert!(!is_replayable_mutation::<crate::data::graphql::SetMangasInLibrary>());
    }

    #[test]
    fn only_building_a_backup_is_long() {
        assert!(is_long_mutation::<CreateBackup>());
        assert!(!is_long_mutation::<FetchChapters>());
    }

    fn upload() -> ApolloUpload {
        ApolloUpload {
            variable: "backup",
            file_name: "a\"b\r\n.tachibk".to_owned(),
            content_type: "application/octet-stream",
            content: Bytes::from_static(b"\x1f\x8bpayload"),
        }
    }

    #[test]
    fn a_multipart_upload_shares_the_file_and_draws_a_fresh_boundary() {
        let upload = upload();
        let operations = Bytes::from_static(br#"{"query":"mutation X($backup: Upload!) { a }","variables":{"backup":null}}"#);
        let (content_type, parts) = upload.multipart(&operations).unwrap();
        let boundary = content_type.strip_prefix("multipart/form-data; boundary=").unwrap().to_owned();
        assert_eq!(boundary.len(), "bunko-".len() + 32);
        assert_ne!(upload.multipart(&operations).unwrap().0, content_type);
        assert!(parts.iter().any(|part| part.as_ptr() == upload.content.as_ptr()));
        assert!(parts.iter().any(|part| part.as_ptr() == operations.as_ptr()));
        let body = String::from_utf8_lossy(&parts.concat()).into_owned();
        let expected = format!(
            "--{boundary}\r\nContent-Disposition: form-data; name=\"operations\"\r\nContent-Type: application/json\r\n\r\n{}\r\n\
             --{boundary}\r\nContent-Disposition: form-data; name=\"map\"\r\nContent-Type: application/json\r\n\r\n{{\"0\":[\"variables.backup\"]}}\r\n\
             --{boundary}\r\nContent-Disposition: form-data; name=\"0\"; filename=\"a_b__.tachibk\"\r\nContent-Type: application/octet-stream\r\n\r\n{}\r\n\
             --{boundary}--\r\n",
            String::from_utf8_lossy(&operations),
            String::from_utf8_lossy(&upload.content),
        );
        assert_eq!(body, expected);
    }

    #[test]
    fn an_answer_keeps_its_data_raw_until_the_caller_reads_it() {
        #[derive(Deserialize, Debug, PartialEq)]
        struct Data {
            a: i64,
        }
        let response = parse_response(br#"{"data":{"a":1}}"#);
        assert_eq!(response.data.as_deref().map(RawValue::get), Some(r#"{"a":1}"#));
        assert_eq!(response.data_or_rejected::<Data>().unwrap(), Data { a: 1 });
        let empty = parse_response(br#"{"data":null,"errors":[{"message":"boom"}]}"#);
        assert!(empty.data.is_none());
        assert_eq!(empty.errors, vec!["boom".to_owned()]);
        assert!(parse_response(b"<html>").exception.is_some());
    }
}
