use std::collections::BTreeMap;

use serde::Deserialize;
use serde_json::json;

use crate::domain::base::ani_list;
use crate::domain::schedule::release_estimate::AniListStatus;
use crate::error::AppResult;

const PER_PAGE: usize = 50;
const QUERY: &str = "query($ids:[Int],$per:Int){Page(perPage:$per){media(id_in:$ids,type:MANGA){id status}}}";

#[derive(Deserialize)]
struct Data {
    #[serde(rename = "Page")]
    page: Option<Page>,
}

#[derive(Deserialize)]
struct Page {
    #[serde(default)]
    media: Vec<Media>,
}

#[derive(Deserialize)]
struct Media {
    id: i64,
    status: Option<String>,
}

pub struct AniListStatuses {
    client: reqwest::Client,
}

impl AniListStatuses {
    pub fn new(client: reqwest::Client) -> Self {
        Self { client }
    }

    pub async fn lookup(&self, ids: &[i64]) -> AppResult<BTreeMap<i64, AniListStatus>> {
        let mut ids = ids.to_vec();
        ids.sort_unstable();
        ids.dedup();
        let mut found = BTreeMap::new();
        for chunk in ids.chunks(PER_PAGE) {
            found.extend(self.page(chunk).await?);
        }
        Ok(found)
    }

    async fn page(&self, ids: &[i64]) -> AppResult<Vec<(i64, AniListStatus)>> {
        let data = ani_list::query::<Data>(&self.client, QUERY, json!({ "ids": ids, "per": PER_PAGE })).await?;
        Ok(data
            .and_then(|d| d.page)
            .map(|p| p.media)
            .unwrap_or_default()
            .into_iter()
            .filter_map(|media| Some((media.id, parse_status(media.status.as_deref()?)?)))
            .collect())
    }
}

fn parse_status(status: &str) -> Option<AniListStatus> {
    AniListStatus::ALL.into_iter().find(|it| screaming_snake(it.as_str()) == status)
}

fn screaming_snake(name: &str) -> String {
    let mut out = String::with_capacity(name.len() + 4);
    for (i, c) in name.char_indices() {
        if i > 0 && c.is_ascii_uppercase() {
            out.push('_');
        }
        out.push(c.to_ascii_uppercase());
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn statuses_read_in_the_api_spelling() {
        assert_eq!(parse_status("RELEASING"), Some(AniListStatus::Releasing));
        assert_eq!(parse_status("NOT_YET_RELEASED"), Some(AniListStatus::NotYetReleased));
        assert_eq!(parse_status("CANCELLED"), Some(AniListStatus::Cancelled));
        assert_eq!(parse_status("Releasing"), None);
        assert_eq!(parse_status("UNKNOWN"), None);
    }

    #[test]
    fn a_page_asks_for_as_many_as_it_sends() {
        let request = ani_list::request(QUERY, json!({ "ids": [1, 2], "per": PER_PAGE }));
        assert_eq!(request["variables"]["per"], PER_PAGE);
        assert!(request["query"].as_str().unwrap().contains("perPage:$per"));
    }
}
