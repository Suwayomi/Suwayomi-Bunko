use crate::core::flow::Flow;
use crate::domain::user::model::login_data::LoginData;

pub trait UserRepository: Send + Sync {
    fn login_ui(&self, username: String, password: String) -> Flow<'_, LoginData>;

    fn refresh_ui(&self, refresh_token: String) -> Flow<'_, String>;

    fn login_simple(&self, username: String, password: String) -> Flow<'_, String>;
}
