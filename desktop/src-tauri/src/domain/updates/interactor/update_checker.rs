use std::path::PathBuf;
use std::sync::Arc;

use reqwest::header::{ACCEPT, ETAG, IF_NONE_MATCH};
use reqwest::StatusCode;
use semver::Version;
use serde::{Deserialize, Serialize};

use crate::core::blocking::blocking_result;
use crate::core::flow::{logged, Flow};
use crate::core::line_file::{LineCodec, LineFile};
use crate::domain::server::http_client::ExternalHttp;
use crate::domain::updates::model::github_release::{GithubRelease, GithubReleaseJson};
use crate::domain::updates::service::update_preferences::UpdatePreferences;
use crate::error::{AppError, AppResult};

const GITHUB_REPO: &str = "Suwayomi/Suwayomi-Bunko";
const TAG_PREFIX: &str = "desktop-v";
pub const VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Debug, Clone, PartialEq, Eq, Serialize, specta::Type)]
#[serde(tag = "type")]
pub enum Update {
    UpdateFound { release: GithubRelease },
    NoUpdatesFound,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Platform {
    Linux,
    Windows,
}

impl Platform {
    pub fn current() -> Self {
        if cfg!(windows) {
            Self::Windows
        } else {
            Self::Linux
        }
    }

    fn installer_suffixes(self) -> &'static [&'static str] {
        match self {
            Self::Linux => &[".appimage", ".deb", ".rpm", ".tar.gz"],
            Self::Windows => &["-setup.exe", ".msi", ".zip"],
        }
    }

    fn has_installer(self, release: &GithubReleaseJson) -> bool {
        release.assets.iter().any(|asset| {
            let name = asset.name.to_ascii_lowercase();
            self.installer_suffixes().iter().any(|suffix| name.ends_with(suffix))
        })
    }
}

pub struct UpdateChecker {
    update_preferences: Arc<UpdatePreferences>,
    external_http: Arc<ExternalHttp>,
    latest_file: Arc<LineFile<LatestReleaseLine>>,
}

impl UpdateChecker {
    pub fn new(update_preferences: Arc<UpdatePreferences>, external_http: Arc<ExternalHttp>, latest_file: PathBuf) -> Self {
        Self { update_preferences, external_http, latest_file: Arc::new(LineFile::new(latest_file)) }
    }

    pub fn release_url() -> String {
        format!("https://github.com/{GITHUB_REPO}/releases/tag/{TAG_PREFIX}{VERSION}")
    }

    pub fn repo_url() -> String {
        format!("https://github.com/{GITHUB_REPO}")
    }

    pub async fn r#await(&self, manual_fetch: bool) -> AppResult<Option<Update>> {
        logged(self.as_flow(manual_fetch), || "Failed to check for updates".to_owned()).await
    }

    pub fn as_flow(&self, manual_fetch: bool) -> Flow<'_, Option<Update>> {
        Box::pin(async move {
            if !manual_fetch && !self.update_preferences.enabled() {
                return Ok(None);
            }
            let latest = self.latest_release().await?;
            Ok(Some(update_from(latest, VERSION)))
        })
    }

    async fn latest_release(&self) -> AppResult<Option<GithubRelease>> {
        let file = Arc::clone(&self.latest_file);
        let known = blocking_result(move || file.load::<Vec<LatestRelease>>()).await.unwrap_or_default().pop();
        let url = format!("https://api.github.com/repos/{GITHUB_REPO}/releases?per_page=100");
        let mut request = self.external_http.client()?.get(url).header(ACCEPT, "application/vnd.github+json");
        if let Some(known) = &known {
            request = request.header(IF_NONE_MATCH, &known.etag);
        }
        let response = request.send().await?;
        let status = response.status();
        if let (StatusCode::NOT_MODIFIED, Some(known)) = (status, known) {
            return Ok(known.release);
        }
        if status == StatusCode::NOT_FOUND {
            return Err(AppError::NotFound(format!("GitHub repository {GITHUB_REPO}")));
        }
        if !status.is_success() {
            return Err(AppError::Status(status.as_u16()));
        }
        let etag = response.headers().get(ETAG).and_then(|value| value.to_str().ok()).map(str::to_owned);
        let release = latest_desktop_release(response.json::<Vec<GithubReleaseJson>>().await?, Platform::current());
        if let Some(etag) = etag {
            let latest = LatestRelease { etag, release: release.clone() };
            let file = Arc::clone(&self.latest_file);
            if let Err(err) = blocking_result(move || file.save([&latest])).await {
                tracing::warn!("Could not keep the latest release: {err}");
            }
        }
        Ok(release)
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
struct LatestRelease {
    etag: String,
    release: Option<GithubRelease>,
}

struct LatestReleaseLine;

impl LineCodec for LatestReleaseLine {
    type Entry = LatestRelease;
    type Ref<'a> = &'a LatestRelease;

    fn encode(latest: &LatestRelease) -> String {
        serde_json::to_string(latest).unwrap_or_default()
    }

    fn decode(line: &str) -> Option<LatestRelease> {
        serde_json::from_str(line).ok()
    }
}

fn update_from(latest: Option<GithubRelease>, current: &str) -> Update {
    let newer = |release: &GithubRelease| match (Version::parse(&release.version), Version::parse(current)) {
        (Ok(latest), Ok(current)) => latest > current,
        _ => false,
    };
    match latest.filter(newer) {
        Some(release) => Update::UpdateFound { release },
        None => Update::NoUpdatesFound,
    }
}

fn latest_desktop_release(releases: Vec<GithubReleaseJson>, platform: Platform) -> Option<GithubRelease> {
    releases
        .into_iter()
        .filter(|release| !release.draft && !release.prerelease && platform.has_installer(release))
        .filter_map(|release| Some((desktop_version(&release.tag_name)?, release)))
        .max_by(|(a, _), (b, _)| a.cmp(b))
        .map(|(version, release)| GithubRelease { version: version.to_string(), ..GithubRelease::from(release) })
}

fn desktop_version(tag: &str) -> Option<Version> {
    let version = Version::parse(tag.strip_prefix(TAG_PREFIX)?).ok()?;
    version.pre.is_empty().then_some(version)
}

#[cfg(test)]
mod tests {
    use super::*;

    const MIXED_RELEASES: &str = r#"[
      {"tag_name":"v1.3.0","name":"Bunko 1.3.0","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/v1.3.0","body":"Android",
       "assets":[{"name":"Bunko-v1.3.0-release.apk"}]},
      {"tag_name":"desktop-v1.4.0","draft":true,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/untagged-1","body":"draft",
       "assets":[{"name":"Suwayomi-Bunko_1.4.0_amd64.AppImage"},{"name":"Suwayomi-Bunko_1.4.0_x64-setup.exe"}]},
      {"tag_name":"desktop-v1.3.0","draft":false,"prerelease":true,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.3.0","body":"pre",
       "assets":[{"name":"Suwayomi-Bunko_1.3.0_amd64.AppImage"},{"name":"Suwayomi-Bunko_1.3.0_x64-setup.exe"}]},
      {"tag_name":"desktop-v1.2.0-rc.1","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.2.0-rc.1","body":"rc",
       "assets":[{"name":"Suwayomi-Bunko_1.2.0-rc.1_amd64.deb"},{"name":"Suwayomi-Bunko_1.2.0-rc.1_x64-setup.exe"}]},
      {"tag_name":"desktop-v1.1.0","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.1.0","body":"Windows only",
       "assets":[{"name":"Suwayomi-Bunko_1.1.0_x64-setup.exe"},{"name":"Suwayomi-Bunko_1.1.0_x64-setup.exe.sig"}]},
      {"tag_name":"v1.2.1","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/v1.2.1","body":"Android",
       "assets":[{"name":"Bunko-v1.2.1-release.apk"}]},
      {"tag_name":"desktop-v1.0.1","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.0.1","body":null,
       "assets":[{"name":"Suwayomi-Bunko_1.0.1_amd64.AppImage"},{"name":"Suwayomi-Bunko_1.0.1_amd64.deb"},
                 {"name":"Suwayomi-Bunko-1.0.1-1.x86_64.rpm"},{"name":"Suwayomi-Bunko_1.0.1_x64-setup.exe"}]},
      {"tag_name":"desktop-v1.0.0","draft":false,"prerelease":false,
       "html_url":"https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.0.0","body":"first",
       "assets":[{"name":"Suwayomi-Bunko_1.0.0_amd64.AppImage"},{"name":"Suwayomi-Bunko_1.0.0_x64-setup.exe"}]}
    ]"#;

    fn releases(json: &str) -> Vec<GithubReleaseJson> {
        serde_json::from_str(json).unwrap()
    }

    fn find_update(releases: Vec<GithubReleaseJson>, current: &str, platform: Platform) -> Update {
        update_from(latest_desktop_release(releases, platform), current)
    }

    fn found(update: Update) -> GithubRelease {
        match update {
            Update::UpdateFound { release } => release,
            Update::NoUpdatesFound => panic!("expected an update"),
        }
    }

    #[test]
    fn android_drafts_prereleases_and_rc_tags_are_skipped_on_linux() {
        let release = found(find_update(releases(MIXED_RELEASES), "1.0.0", Platform::Linux));
        assert_eq!(release.version, "1.0.1");
        assert_eq!(release.release_link, "https://github.com/Suwayomi/Suwayomi-Bunko/releases/tag/desktop-v1.0.1");
        assert_eq!(release.info, "");
    }

    #[test]
    fn a_release_counts_only_with_an_installer_for_this_os() {
        let release = found(find_update(releases(MIXED_RELEASES), "1.0.0", Platform::Windows));
        assert_eq!(release.version, "1.1.0");
        assert_eq!(release.info, "Windows only");
        assert_eq!(find_update(releases(MIXED_RELEASES), "1.0.1", Platform::Linux), Update::NoUpdatesFound);
        let sig_only = r#"[{"tag_name":"desktop-v2.0.0","html_url":"u","body":"","assets":[{"name":"Suwayomi-Bunko_2.0.0_x64-setup.exe.sig"}]}]"#;
        assert_eq!(find_update(releases(sig_only), "1.0.0", Platform::Windows), Update::NoUpdatesFound);
    }

    #[test]
    fn android_releases_alone_are_never_an_update() {
        let android = r#"[
          {"tag_name":"v1.2.1","draft":false,"prerelease":false,"html_url":"u","body":"",
           "assets":[{"name":"Bunko-v1.2.1-release.apk"},{"name":"Bunko-v1.2.1.tar.gz"}]},
          {"tag_name":"v9.0.0","draft":false,"prerelease":false,"html_url":"u","body":"","assets":[{"name":"Bunko.AppImage"}]}
        ]"#;
        assert_eq!(find_update(releases(android), "1.0.0", Platform::Linux), Update::NoUpdatesFound);
        assert_eq!(find_update(releases(android), "1.0.0", Platform::Windows), Update::NoUpdatesFound);
        assert_eq!(find_update(Vec::new(), "1.0.0", Platform::Linux), Update::NoUpdatesFound);
    }

    #[test]
    fn the_running_version_or_an_older_one_is_no_update() {
        assert_eq!(find_update(releases(MIXED_RELEASES), "1.1.0", Platform::Windows), Update::NoUpdatesFound);
        assert_eq!(find_update(releases(MIXED_RELEASES), "1.2.0", Platform::Linux), Update::NoUpdatesFound);
        assert_eq!(find_update(releases(MIXED_RELEASES), "not a version", Platform::Linux), Update::NoUpdatesFound);
    }

    #[test]
    fn desktop_tags_parse_as_semver_without_the_prefix() {
        assert_eq!(desktop_version("desktop-v1.0.0"), Some(Version::new(1, 0, 0)));
        assert_eq!(desktop_version("desktop-v1.10.0"), Some(Version::new(1, 10, 0)));
        assert_eq!(desktop_version("desktop-v1.0.0+build.5"), Version::parse("1.0.0+build.5").ok());
        assert_eq!(desktop_version("v1.2.1"), None);
        assert_eq!(desktop_version("desktop-1.0.0"), None);
        assert_eq!(desktop_version("desktop-v1.0"), None);
        assert_eq!(desktop_version("desktop-v1.1.0-beta.1"), None);
        assert!(desktop_version("desktop-v1.10.0") > desktop_version("desktop-v1.9.3"));
    }

    #[test]
    fn the_running_version_is_semver() {
        assert!(Version::parse(VERSION).is_ok());
        assert!(UpdateChecker::release_url().ends_with(&format!("/releases/tag/desktop-v{VERSION}")));
        let config: serde_json::Value = serde_json::from_str(include_str!("../../../../tauri.conf.json")).unwrap();
        assert_eq!(config["version"], VERSION);
        assert_eq!(config["identifier"], "dev.bunko.desktop");
        let package: serde_json::Value = serde_json::from_str(include_str!("../../../../../package.json")).unwrap();
        assert_eq!(package["version"], VERSION);
    }

    #[test]
    fn the_kept_release_is_checked_against_the_running_version() {
        let latest = latest_desktop_release(releases(MIXED_RELEASES), Platform::Linux);
        let kept = LatestRelease { etag: "W/\"abc\"".to_owned(), release: latest };
        let line = LatestReleaseLine::encode(&kept);
        assert!(!line.contains('\n'));
        let read = LatestReleaseLine::decode(&line).unwrap();
        assert_eq!(read, kept);
        assert!(matches!(update_from(read.release.clone(), "1.0.0"), Update::UpdateFound { .. }));
        assert_eq!(update_from(read.release, "1.0.1"), Update::NoUpdatesFound);
        assert_eq!(update_from(None, "1.0.0"), Update::NoUpdatesFound);
    }

    #[test]
    fn github_release_reads_the_api_names() {
        let json = br#"{"tag_name":"desktop-v0.2.0","body":"notes","html_url":"https://github.com/x/y/releases/tag/desktop-v0.2.0","id":1}"#;
        let release = GithubRelease::from(serde_json::from_slice::<GithubReleaseJson>(json).unwrap());
        assert_eq!(release.version, "desktop-v0.2.0");
        assert_eq!(release.info, "notes");
        let without_body = GithubRelease::from(serde_json::from_slice::<GithubReleaseJson>(br#"{"tag_name":"v1","body":null,"html_url":"u"}"#).unwrap());
        assert_eq!(without_body.info, "");
    }
}
