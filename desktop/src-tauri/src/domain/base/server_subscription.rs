use std::future::Future;

use serde::{Deserialize, Serialize};

use crate::core::flow::StreamFlow;
use crate::error::AppError;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize, specta::Type)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ServiceStatus {
    #[default]
    Starting,
    Running,
    Stopped,
}

pub trait ServerSubscription: Send + Sync {
    const NAME: &'static str;
    type Update: Send;

    fn subscription(&self) -> StreamFlow<'_, Self::Update>;

    fn receive(&self, update: Self::Update) -> impl Future<Output = ()> + Send;

    fn connecting(&self, stalled: bool, failure: Option<&AppError>);
}
