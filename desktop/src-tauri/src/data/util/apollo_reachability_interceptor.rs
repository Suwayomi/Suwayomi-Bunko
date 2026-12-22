use std::sync::Arc;

use super::apollo_errors::{ApolloException, ApolloResponse};
use super::apollo_utils::{ApolloInterceptor, ApolloInterceptorChain, ApolloRequest, BoxFuture};
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::server_reachability::ServerReachability;

pub struct ApolloReachabilityInterceptor {
    reachability: Arc<ServerReachability>,
}

impl ApolloReachabilityInterceptor {
    pub fn new(reachability: Arc<ServerReachability>) -> Self {
        Self { reachability }
    }
}

impl ApolloInterceptor for ApolloReachabilityInterceptor {
    fn intercept<'a>(&'a self, request: ApolloRequest, chain: ApolloInterceptorChain<'a>) -> BoxFuture<'a, ApolloResponse> {
        Box::pin(async move {
            let response = chain.proceed(request).await;
            match &response.exception {
                Some(ApolloException::Network(err)) => {
                    if err.connection_error() != Some(ConnectionError::Timeout) {
                        self.reachability.report_unreachable();
                    }
                }
                _ => self.reachability.report_reachable(),
            }
            response
        })
    }
}
