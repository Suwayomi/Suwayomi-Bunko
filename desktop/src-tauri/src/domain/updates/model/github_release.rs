use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, specta::Type)]
pub struct GithubRelease {
    pub version: String,
    pub info: String,
    pub release_link: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct GithubReleaseJson {
    pub tag_name: String,
    pub body: Option<String>,
    pub html_url: String,
    #[serde(default)]
    pub draft: bool,
    #[serde(default)]
    pub prerelease: bool,
    #[serde(default)]
    pub assets: Vec<GithubAssetJson>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct GithubAssetJson {
    pub name: String,
}

impl From<GithubReleaseJson> for GithubRelease {
    fn from(json: GithubReleaseJson) -> Self {
        Self { version: json.tag_name, info: json.body.unwrap_or_default(), release_link: json.html_url }
    }
}
