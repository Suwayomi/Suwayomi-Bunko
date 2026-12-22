use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{login, refresh_access_token, Login, RefreshAccessToken};
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::server::bounded_read::read_bytes_capped;
use crate::domain::server::connection_error::ConnectionError;
use crate::domain::server::http_client::{session_cookie, session_header, Call, Http};
use crate::domain::user::model::login_data::LoginData;
use crate::domain::user::service::user_repository::UserRepository;
use crate::error::AppError;

const LOGIN_PAGE: &str = "login.html";
const CSRF_FIELD: &str = "csrf-token";
const MAX_LOGIN_PAGE_BYTES: u64 = 1 << 20;

pub struct UserRepositoryImpl {
    apollo_client_no_auth: Arc<ApolloClient>,
    http_no_auth: Arc<Http>,
}

impl UserRepositoryImpl {
    pub fn new(apollo_client_no_auth: Arc<ApolloClient>, http_no_auth: Arc<Http>) -> Self {
        Self { apollo_client_no_auth, http_no_auth }
    }
}

impl UserRepository for UserRepositoryImpl {
    fn login_ui(&self, username: String, password: String) -> Flow<'_, LoginData> {
        Box::pin(async move {
            let data = self.apollo_client_no_auth.mutation::<Login>(login::Variables { username, password }).await?;
            Ok(LoginData { refresh_token: data.login.refresh_token, access_token: data.login.access_token })
        })
    }

    fn refresh_ui(&self, refresh_token: String) -> Flow<'_, String> {
        Box::pin(async move {
            let data = self
                .apollo_client_no_auth
                .mutation::<RefreshAccessToken>(refresh_access_token::Variables { refresh_token })
                .await?;
            Ok(data.refresh_token.access_token)
        })
    }

    fn login_simple(&self, username: String, password: String) -> Flow<'_, String> {
        Box::pin(async move {
            let form = self.http_no_auth.execute(&Call::get(LOGIN_PAGE), &[]).await?;
            let form_session = session_cookie(&form).and_then(|session| session_header(&session));
            let mut fields = vec![("user".to_owned(), username), ("pass".to_owned(), password)];
            if let Some(token) = csrf_token(&String::from_utf8_lossy(&read_bytes_capped(form, MAX_LOGIN_PAGE_BYTES).await?)) {
                fields.push((CSRF_FIELD.to_owned(), token));
            }
            let response = self.http_no_auth.send_with(&Call::post_form(LOGIN_PAGE, fields), form_session).await?;
            let session = if response.status().is_redirection() { session_cookie(&response) } else { None };
            session.ok_or_else(|| {
                AppError::connection(ConnectionError::Unauthorized, "The server did not accept the username or password")
            })
        })
    }
}

fn csrf_token(login_page: &str) -> Option<String> {
    let name = login_page.find(&format!("name=\"{CSRF_FIELD}\""))?;
    let start = login_page[..name].rfind('<')?;
    let input = login_page[start..].split('>').next()?;
    let value = input.split_once("value=\"")?.1.split('"').next()?;
    (!value.is_empty()).then(|| value.to_owned())
}

#[cfg(test)]
mod tests {
    use super::csrf_token;

    #[test]
    fn the_login_pages_token_is_found_in_any_attribute_order() {
        let page = |input: &str| format!(r#"<form><input name="user" value="u"/>{input}<input value="other"/></form>"#);
        assert_eq!(csrf_token(&page(r#"<input type="hidden" name="csrf-token" value="a-1"/>"#)).as_deref(), Some("a-1"));
        assert_eq!(csrf_token(&page(r#"<input value="b-2" name="csrf-token">"#)).as_deref(), Some("b-2"));
        assert_eq!(csrf_token(&page(r#"<input name="csrf-token" value="">"#)), None);
        assert_eq!(csrf_token(&page("")), None);
    }
}
