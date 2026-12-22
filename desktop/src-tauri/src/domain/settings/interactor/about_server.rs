use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::settings::model::about::About;
use crate::domain::settings::service::settings_repository::SettingsRepository;
use crate::error::AppResult;

pub struct AboutServer {
    settings_repository: Arc<dyn SettingsRepository>,
}

impl AboutServer {
    pub fn new(settings_repository: Arc<dyn SettingsRepository>) -> Self {
        Self { settings_repository }
    }

    pub async fn r#await(&self) -> AppResult<About> {
        logged(self.as_flow(), || "Failed to get server information".to_owned()).await
    }

    pub fn as_flow(&self) -> Flow<'_, About> {
        self.settings_repository.about_server()
    }
}
