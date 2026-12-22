use super::apollo_errors::{ApolloException, ApolloResponse};
use super::apollo_utils::{ApolloInterceptor, ApolloInterceptorChain, ApolloRequest, BoxFuture};
use crate::core::cadence::GRAPHQL_RETRY;

const RETRYABLE_HTTP_STATUS: [u16; 3] = [502, 503, 504];

pub struct ApolloRetryInterceptor;

impl ApolloInterceptor for ApolloRetryInterceptor {
    fn intercept<'a>(&'a self, request: ApolloRequest, chain: ApolloInterceptorChain<'a>) -> BoxFuture<'a, ApolloResponse> {
        if !request.replayable {
            return chain.proceed(request);
        }
        Box::pin(async move {
            let mut failures = 0;
            loop {
                let response = chain.proceed(request.clone()).await;
                let wait = GRAPHQL_RETRY.retry(failures).filter(|_| is_transient_failure(&response));
                let Some(wait) = wait else {
                    return response;
                };
                tokio::time::sleep(wait).await;
                failures += 1;
            }
        })
    }
}

fn is_transient_failure(response: &ApolloResponse) -> bool {
    match &response.exception {
        Some(ApolloException::Network(err)) => !err.is_connect_timeout(),
        Some(ApolloException::Http(status)) => RETRYABLE_HTTP_STATUS.contains(status),
        _ => false,
    }
}
