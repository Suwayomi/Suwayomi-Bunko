use crate::error::{AppError, AppResult};

pub async fn blocking<T: Send + 'static>(work: impl FnOnce() -> T + Send + 'static) -> AppResult<T> {
    tauri::async_runtime::spawn_blocking(work).await.map_err(|err| AppError::Platform(format!("A background task failed: {err}")))
}

pub async fn blocking_result<T: Send + 'static>(work: impl FnOnce() -> AppResult<T> + Send + 'static) -> AppResult<T> {
    blocking(work).await?
}
