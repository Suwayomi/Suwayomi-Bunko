use serde::de::DeserializeOwned;
use serde::Deserialize;

use crate::error::{AppError, AppResult};

const API: &str = "https://graphql.anilist.co";

#[derive(Deserialize)]
struct Answer<T> {
    data: Option<T>,
}

pub fn request(query: &str, variables: serde_json::Value) -> serde_json::Value {
    serde_json::json!({ "query": query, "variables": variables })
}

pub async fn query<T: DeserializeOwned>(client: &reqwest::Client, query: &str, variables: serde_json::Value) -> AppResult<Option<T>> {
    let response = client.post(API).json(&request(query, variables)).send().await?;
    let status = response.status();
    if !status.is_success() {
        return Err(AppError::Status(status.as_u16()));
    }
    Ok(response.json::<Answer<T>>().await?.data)
}

#[cfg(test)]
pub fn decode<T: DeserializeOwned>(body: &str) -> AppResult<Option<T>> {
    Ok(serde_json::from_str::<Answer<T>>(body)?.data)
}
