use crate::error::{AppError, AppResult};

pub async fn read_bytes_capped(mut response: reqwest::Response, limit: u64) -> AppResult<Vec<u8>> {
    if response.content_length().is_some_and(|len| len > limit) {
        return Err(AppError::TooLarge(limit));
    }
    let mut bytes = Vec::with_capacity(usize::try_from(response.content_length().unwrap_or(0).min(limit)).unwrap_or(0));
    while let Some(chunk) = response.chunk().await? {
        if bytes.len() as u64 + chunk.len() as u64 > limit {
            return Err(AppError::TooLarge(limit));
        }
        bytes.extend_from_slice(&chunk);
    }
    Ok(bytes)
}
