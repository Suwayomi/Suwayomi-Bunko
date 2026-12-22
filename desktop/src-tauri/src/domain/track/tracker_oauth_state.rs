use serde::{Deserialize, Serialize};
use url::form_urlencoded;
use url::Url;

pub const TRACKER_OAUTH_PATH: &str = "/tracker-oauth";

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OAuthState {
    pub redirect_url: String,
    pub tracker_id: i32,
    pub tracker_name: String,
    pub nonce: String,
}

pub fn loopback_redirect(port: u16) -> String {
    format!("http://127.0.0.1:{port}{TRACKER_OAUTH_PATH}")
}

pub fn auth_url_with_state(auth_url: &str, state: &OAuthState) -> String {
    let separator = if auth_url.contains('?') { '&' } else { '?' };
    let json = serde_json::to_string(state).unwrap_or_default();
    let encoded: String = form_urlencoded::byte_serialize(json.as_bytes()).collect();
    format!("{auth_url}{separator}state={encoded}")
}

pub fn parse_oauth_state(uri: &str, redirect: &str) -> Option<OAuthState> {
    let rest = uri.strip_prefix(redirect)?;
    if !matches!(rest.chars().next(), None | Some('?' | '#' | '/')) {
        return None;
    }
    let url = Url::parse(uri).ok()?;
    let from_query = url.query_pairs().find(|(k, _)| k == "state").map(|(_, v)| v.into_owned());
    let raw = from_query.or_else(|| form_urlencoded::parse(url.fragment()?.as_bytes()).find(|(k, _)| k == "state").map(|(_, v)| v.into_owned()))?;
    serde_json::from_str::<OAuthState>(&raw).ok().filter(|state| state.redirect_url == redirect)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn state(redirect: &str) -> OAuthState {
        OAuthState { redirect_url: redirect.to_owned(), tracker_id: 2, tracker_name: "AniList".to_owned(), nonce: "ab12".to_owned() }
    }

    #[test]
    fn state_rides_along_in_the_auth_url_and_comes_back_from_query_or_fragment() {
        let redirect = loopback_redirect(4711);
        let url = auth_url_with_state("https://anilist.co/api/v2/oauth/authorize?client_id=1&response_type=token", &state(&redirect));
        assert!(url.contains("&state=%7B%22redirectUrl%22"));
        let encoded = url.split("state=").nth(1).unwrap();
        let fragment = format!("{redirect}#access_token=t&token_type=Bearer&state={encoded}");
        assert_eq!(parse_oauth_state(&fragment, &redirect), Some(state(&redirect)));
        let query = format!("{redirect}?code=c&state={encoded}");
        assert_eq!(parse_oauth_state(&query, &redirect), Some(state(&redirect)));
        assert!(auth_url_with_state("https://example.com/authorize", &state(&redirect)).starts_with("https://example.com/authorize?state="));
    }

    #[test]
    fn other_addresses_and_foreign_states_are_ignored() {
        let redirect = loopback_redirect(4711);
        let encoded: String = form_urlencoded::byte_serialize(serde_json::to_string(&state(&redirect)).unwrap().as_bytes()).collect();
        assert_eq!(parse_oauth_state(&format!("http://127.0.0.1:4711/tracker-oauthx?state={encoded}"), &redirect), None);
        assert_eq!(parse_oauth_state(&format!("http://127.0.0.1:4712/tracker-oauth?state={encoded}"), &redirect), None);
        let other = loopback_redirect(4712);
        let foreign: String = form_urlencoded::byte_serialize(serde_json::to_string(&state(&other)).unwrap().as_bytes()).collect();
        assert_eq!(parse_oauth_state(&format!("{redirect}?state={foreign}"), &redirect), None);
        assert_eq!(parse_oauth_state(&format!("{redirect}?code=c"), &redirect), None);
    }
}
