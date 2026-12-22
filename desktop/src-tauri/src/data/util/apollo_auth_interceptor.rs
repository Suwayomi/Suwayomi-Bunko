use std::sync::Arc;

use serde_json::{json, Value};

use super::apollo_errors::{ApolloException, ApolloResponse, AUTH_WS_CLOSE_CODES};
use super::apollo_utils::{ApolloInterceptor, ApolloInterceptorChain, ApolloRequest, BoxFuture};
use super::web_socket_network_transport::SubscriptionRequest;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::connection_error::looks_unauthorized;
use crate::domain::server::http_client::auth_header;
use crate::domain::server::model::auth::Auth;
use crate::domain::server::service::server_preferences::ServerPreferences;
use crate::domain::user::interactor::user_refresh_ui::LazyUserRefreshUI;
use crate::domain::user::service::user_preferences::UserPreferences;
use crate::error::AppError;

const AUTH_HTTP_STATUS: [u16; 2] = [401, 403];

pub struct ApolloAuthInterceptor {
    user_preferences: Arc<UserPreferences>,
    server_preferences: Arc<ServerPreferences>,
    user_refresh_ui: LazyUserRefreshUI,
}

impl ApolloAuthInterceptor {
    pub fn new(user_preferences: Arc<UserPreferences>, server_preferences: Arc<ServerPreferences>, user_refresh_ui: LazyUserRefreshUI) -> Self {
        Self { user_preferences, server_preferences, user_refresh_ui }
    }

    async fn recover(&self, auth: Auth, used_credential: &str) -> bool {
        match self.user_refresh_ui.get() {
            Some(user_refresh_ui) => user_refresh_ui.recover(auth, used_credential).await.is_some(),
            None => false,
        }
    }

    pub fn connection_payload(&self) -> Option<Value> {
        if self.server_preferences.auth() != Auth::Ui {
            return None;
        }
        let token = self.user_preferences.ui_access_token().get();
        (!token.is_empty()).then(|| json!({ "Authorization": token }))
    }

    pub fn with_subscription_auth(&self, mut request: SubscriptionRequest) -> (SubscriptionRequest, Auth, String) {
        let auth = self.server_preferences.auth();
        if let Some(header) = auth_header(auth, &self.server_preferences, &self.user_preferences) {
            request.headers.retain(|(name, _)| *name != header.0);
            request.headers.push(header);
        }
        request.connection_payload = self.connection_payload();
        (request, auth, self.user_preferences.credential(auth))
    }

    pub async fn recover_subscription(&self, operation_name: &str, auth: Auth, used_credential: &str) -> bool {
        let recovered = self.recover(auth, used_credential).await;
        if recovered {
            tracing::warn!("{operation_name} - Auth rejected, resubscribing with a renewed session");
        }
        recovered
    }

    fn with_auth(&self, request: ApolloRequest, auth: Auth) -> ApolloRequest {
        match auth_header(auth, &self.server_preferences, &self.user_preferences) {
            Some(header) => request.with_header(header),
            None => request,
        }
    }
}

impl ApolloInterceptor for ApolloAuthInterceptor {
    fn intercept<'a>(&'a self, request: ApolloRequest, chain: ApolloInterceptorChain<'a>) -> BoxFuture<'a, ApolloResponse> {
        Box::pin(async move {
            let auth = self.server_preferences.auth();
            let used_credential = self.user_preferences.credential(auth);
            let response = chain.proceed(self.with_auth(request.clone(), auth)).await;
            if is_auth_failure(&response) && self.recover(auth, &used_credential).await {
                tracing::warn!("{} - Auth rejected, retrying with a renewed session", request.operation_name);
                return chain.proceed(self.with_auth(request, auth)).await;
            }
            response
        })
    }
}

pub fn is_auth_failure(response: &ApolloResponse) -> bool {
    match &response.exception {
        Some(ApolloException::Http(status)) if AUTH_HTTP_STATUS.contains(status) => true,
        Some(ApolloException::WebSocketClosed(code, _)) if AUTH_WS_CLOSE_CODES.contains(code) => true,
        Some(exception) if looks_unauthorized(&exception.message()) => true,
        _ => response.errors.iter().any(|e| looks_unauthorized(e)),
    }
}

pub fn is_auth_error(err: &AppError) -> bool {
    err.connection_error() == Some(ConnectionError::Unauthorized)
}
