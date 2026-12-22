use serde::Deserialize;
use serde_json::json;

use crate::domain::base::ani_list;
use crate::error::AppError;

const QUERY: &str = "query($s:String){Media(search:$s,type:MANGA){coverImage{extraLarge large}}}";

pub enum CoverLookup {
    Found(String),
    NotFound,
    Failed(AppError),
}

#[derive(Deserialize)]
struct Data {
    #[serde(rename = "Media")]
    media: Option<Media>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Media {
    cover_image: Option<CoverImage>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CoverImage {
    extra_large: Option<String>,
    large: Option<String>,
}

fn cover_url(data: Option<Data>) -> Option<String> {
    let cover = data?.media?.cover_image?;
    cover.extra_large.or(cover.large).filter(|url| url.starts_with("https://"))
}

pub async fn lookup(client: &reqwest::Client, title: &str) -> CoverLookup {
    match ani_list::query::<Data>(client, QUERY, json!({ "s": title })).await {
        Ok(data) => cover_url(data).map_or(CoverLookup::NotFound, CoverLookup::Found),
        Err(AppError::Status(404)) => CoverLookup::NotFound,
        Err(err) => CoverLookup::Failed(err),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn cover(body: &str) -> Option<String> {
        cover_url(ani_list::decode(body).unwrap())
    }

    #[test]
    fn picks_the_largest_https_cover() {
        let hit = r#"{"data":{"Media":{"coverImage":{"extraLarge":"https://s4.anilist.co/x.jpg","large":"https://s4.anilist.co/m.jpg"}}}}"#;
        assert_eq!(cover(hit).as_deref(), Some("https://s4.anilist.co/x.jpg"));
        let large = r#"{"data":{"Media":{"coverImage":{"extraLarge":null,"large":"https://s4.anilist.co/m.jpg"}}}}"#;
        assert_eq!(cover(large).as_deref(), Some("https://s4.anilist.co/m.jpg"));
        assert_eq!(cover(r#"{"data":{"Media":{"coverImage":{"extraLarge":"http://x/y.jpg"}}}}"#), None);
        assert_eq!(cover(r#"{"errors":[{"status":404}],"data":{"Media":null}}"#), None);
    }

    #[test]
    fn query_carries_the_title_as_a_variable() {
        let request = ani_list::request(QUERY, json!({ "s": "Yotsuba \"&\" friends" }));
        assert_eq!(request["variables"]["s"], "Yotsuba \"&\" friends");
        assert!(request["query"].as_str().unwrap().contains("type:MANGA"));
    }
}
