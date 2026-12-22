use std::time::Duration;

use reqwest::header::CONTENT_TYPE;

use crate::domain::server::http_client::{hides_unauthorized, PROBE_QUERY};
use crate::domain::server::model::server_url_preference::{parse_server_url, server_resource};
use crate::domain::server::server_failover::has_explicit_port;

const SUWAYOMI_PORT: u16 = 4567;
const HTTPS_PORT: u16 = 443;
const HTTP_PORT: u16 = 80;
const PROBE_TIMEOUT: Duration = Duration::from_secs(4);

#[derive(Default)]
pub struct DetectServerPort;

impl DetectServerPort {
    pub async fn r#await(&self, server: &str, path_prefix: &str) -> Option<u16> {
        let trimmed = server.trim();
        let with_scheme = if trimmed.contains("://") { trimmed.to_owned() } else { format!("http://{trimmed}") };
        if has_explicit_port(&with_scheme) {
            return None;
        }
        let base = parse_server_url(trimmed, 0, path_prefix)?;
        let candidates = if base.scheme() == "https" { [HTTPS_PORT, SUWAYOMI_PORT] } else { [SUWAYOMI_PORT, HTTP_PORT] };
        let client = reqwest::Client::builder().timeout(PROBE_TIMEOUT).no_proxy().build().ok()?;
        let [first, second] = candidates.map(|port| answers(client.clone(), parse_server_url(trimmed, port, path_prefix)));
        let (first, second) = tokio::join!(first, second);
        [(candidates[0], first), (candidates[1], second)].into_iter().find(|(_, found)| *found).map(|(port, _)| port)
    }
}

async fn answers(client: reqwest::Client, base: Option<url::Url>) -> bool {
    let Some(url) = base.and_then(|base| server_resource(&base, "api/graphql")) else {
        return false;
    };
    match client.post(url).header(CONTENT_TYPE, "application/json").body(PROBE_QUERY).send().await {
        Ok(response) if matches!(response.status().as_u16(), 401 | 403) || hides_unauthorized(&response) => true,
        Ok(response) if response.status().is_success() => {
            response.text().await.is_ok_and(|text| text.contains("\"data\"") || text.contains("\"errors\""))
        }
        _ => false,
    }
}
