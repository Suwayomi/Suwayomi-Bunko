use std::collections::HashMap;
use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::graphql::{
    fetch_latest_manga, fetch_popular_manga, fetch_search_manga, get_source, get_source_list, delete_manga_meta, get_category_manga, get_library_manga, get_library_manga_from_source, get_library_manga_with_title, get_last_read_chapter, get_manga, get_mangas, get_read_history, get_release_schedule, refresh_manga, set_manga_meta, DeleteMangaMeta,
    GetManga, GetMangas, RefreshManga, SetMangaMeta,
};
use crate::data::scalars::long_string_scalar::int;
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::chapter::model::chapter_list_options::ChapterListOptions;
use crate::domain::manga::model::manga::{Manga, MangaMeta, MangaStatus, UpdateStrategy};
use crate::domain::manga::service::manga_repository::MangaRepository;
use crate::domain::source::model::source::Source;
use crate::domain::base::meta_key::MetaKey;

pub struct MangaRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl MangaRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl MangaRepository for MangaRepositoryImpl {
    fn get_manga(&self, manga_id: i64) -> Flow<'_, Manga> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetManga>(get_manga::Variables { id: manga_id }).await?;
            let source = data.manga.source.map(|s| Arc::new(s.to_source()));
            Ok(data.manga.manga_fragment.to_manga(source))
        })
    }

    fn get_mangas(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<Manga>> {
        Box::pin(async move {
            if manga_ids.is_empty() {
                return Ok(Vec::new());
            }
            let data = self.apollo_client.query::<GetMangas>(get_mangas::Variables { ids: manga_ids }).await?;
            let mut sources = SharedSources::default();
            Ok(data.mangas.nodes.into_iter().map(|m| {
                let source = m.source.map(|s| sources.share(s));
                m.manga_fragment.to_manga(source)
            }).collect())
        })
    }

    fn refresh_manga(&self, manga_id: i64) -> Flow<'_, Manga> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<RefreshManga>(refresh_manga::Variables { id: manga_id }).await?;
            let manga = data.fetch_manga.answered("refresh the entry")?.manga;
            let source = manga.source.map(|s| Arc::new(s.to_source()));
            Ok(manga.manga_fragment.to_manga(source))
        })
    }

    fn update_manga_meta(&self, manga_id: i64, key: MetaKey, value: String) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<SetMangaMeta>(set_manga_meta::Variables { manga_id, key: key.as_str().to_owned(), value }).await?;
            Ok(())
        })
    }

    fn delete_manga_meta(&self, manga_id: i64, key: MetaKey) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<DeleteMangaMeta>(delete_manga_meta::Variables { manga_id, key: key.as_str().to_owned() }).await?;
            Ok(())
        })
    }
}

pub trait ToManga {
    fn to_manga(self, source: Option<Arc<Source>>) -> Manga;
}

pub trait ToLibraryManga {
    fn to_manga(self, sources: &mut SharedSources) -> Manga;
}

pub trait ToSource {
    fn id(&self) -> i64;
    fn to_source(self) -> Source;
}

#[derive(Default)]
pub struct SharedSources(HashMap<i64, Arc<Source>>);

impl SharedSources {
    pub fn share(&mut self, source: impl ToSource) -> Arc<Source> {
        Arc::clone(self.0.entry(source.id()).or_insert_with(|| Arc::new(source.to_source())))
    }
}

fn to_manga_meta(entries: impl IntoIterator<Item = (String, String)>) -> MangaMeta {
    let mut values: HashMap<String, String> = entries.into_iter().collect();
    MangaMeta {
        bunko_reader_mode: values.remove(MetaKey::ReaderMode.as_str()).unwrap_or_default(),
        chapter_options: values.remove(MetaKey::ChapterOptions.as_str()).and_then(|value| decode_chapter_options(&value)),
        orientation: values.remove(MetaKey::Orientation.as_str()),
    }
}

fn decode_chapter_options(value: &str) -> Option<ChapterListOptions> {
    serde_json::from_str(value).map_err(|err| tracing::warn!("Ignoring unreadable chapter options: {err}")).ok()
}

macro_rules! manga_status {
    ($module:ident, $status:expr) => {
        match $status {
            $module::MangaStatus::ONGOING => MangaStatus::Ongoing,
            $module::MangaStatus::COMPLETED => MangaStatus::Completed,
            $module::MangaStatus::LICENSED => MangaStatus::Licensed,
            $module::MangaStatus::PUBLISHING_FINISHED => MangaStatus::PublishingFinished,
            $module::MangaStatus::CANCELLED => MangaStatus::Cancelled,
            $module::MangaStatus::ON_HIATUS => MangaStatus::OnHiatus,
            _ => MangaStatus::Unknown,
        }
    };
}

macro_rules! update_strategy {
    ($module:ident, $strategy:expr) => {
        match $strategy {
            $module::UpdateStrategy::ONLY_FETCH_ONCE => UpdateStrategy::OnlyFetchOnce,
            _ => UpdateStrategy::AlwaysUpdate,
        }
    };
}

macro_rules! manga_fragment {
    ($($module:ident),+) => {$(
        impl ToManga for $module::MangaFragment {
            fn to_manga(self, source: Option<Arc<Source>>) -> Manga {
                Manga {
                    id: self.id,
                    source_id: self.source_id.to_string(),
                    url: self.url,
                    title: self.title,
                    thumbnail_url: self.thumbnail_url,
                    thumbnail_url_last_fetched: self.thumbnail_url_last_fetched.map_or(0, i64::from),
                    initialized: self.initialized,
                    artist: self.artist,
                    author: self.author,
                    description: self.description,
                    genre: self.genre,
                    status: manga_status!($module, self.status),
                    in_library: self.in_library,
                    source,
                    update_strategy: update_strategy!($module, self.update_strategy),
                    meta: to_manga_meta(self.meta.into_iter().map(|m| (m.key, m.value))),
                    real_url: self.real_url,
                    last_fetched_at: self.last_fetched_at.map(i64::from),
                    chapters_last_fetched_at: self.chapters_last_fetched_at.map(i64::from),
                    in_library_at: self.in_library_at.0,
                    unread_count: None,
                    download_count: None,
                    chapter_count: None,
                    last_chapter_read_time: None,
                    age: self.age.map(i64::from),
                    chapters_age: None,
                    bookmark_count: None,
                    latest_upload_at: None,
                    latest_fetch_at: None,
                    last_read_at: None,
                }
            }
        }
    )+};
}

macro_rules! library_manga_fragment {
    ($($module:ident),+) => {$(
        impl ToLibraryManga for $module::LibraryMangaFragment {
            fn to_manga(self, sources: &mut SharedSources) -> Manga {
                let last_read_chapter = self.last_read_chapter.map(|c| c.last_read_at.0).unwrap_or(0);
                let latest_read_chapter = self.latest_read_chapter.map(|c| c.last_read_at.0).unwrap_or(0);
                Manga {
                    id: self.id,
                    source_id: self.source_id.to_string(),
                    url: self.url,
                    title: self.title,
                    thumbnail_url: self.thumbnail_url,
                    thumbnail_url_last_fetched: self.thumbnail_url_last_fetched.map_or(0, i64::from),
                    initialized: self.initialized,
                    artist: self.artist,
                    author: self.author,
                    description: self.description,
                    genre: self.genre,
                    status: manga_status!($module, self.status),
                    in_library: self.in_library,
                    source: self.source.map(|s| sources.share(s)),
                    update_strategy: update_strategy!($module, self.update_strategy),
                    meta: to_manga_meta(self.meta.into_iter().map(|m| (m.key, m.value))),
                    real_url: self.real_url,
                    last_fetched_at: self.last_fetched_at.map(i64::from),
                    chapters_last_fetched_at: self.chapters_last_fetched_at.map(i64::from),
                    in_library_at: self.in_library_at.0,
                    unread_count: Some(int(self.unread_count)),
                    download_count: Some(int(self.download_count)),
                    chapter_count: Some(int(self.chapters.total_count)),
                    last_chapter_read_time: Some(last_read_chapter),
                    age: self.age.map(i64::from),
                    chapters_age: None,
                    bookmark_count: Some(int(self.bookmark_count)),
                    latest_upload_at: self.latest_uploaded_chapter.map(|c| c.upload_date.0),
                    latest_fetch_at: self.latest_fetched_chapter.map(|c| c.fetched_at.0),
                    last_read_at: Some(latest_read_chapter.max(last_read_chapter)).filter(|at| *at > 0),
                }
            }
        }
    )+};
}

macro_rules! source_fragment {
    ($($module:ident),+) => {$(
        impl ToSource for $module::SourceFragment {
            fn id(&self) -> i64 {
                self.id.0
            }

            fn to_source(self) -> Source {
                Source {
                    id: self.id.to_string(),
                    name: self.name,
                    lang: self.lang,
                    icon_url: self.icon_url,
                    supports_latest: self.supports_latest,
                    is_configurable: self.is_configurable,
                    is_nsfw: self.is_nsfw,
                    display_name: self.display_name,
                }
            }
        }
    )+};
}

manga_fragment!(get_manga, get_mangas, get_release_schedule, get_library_manga, get_library_manga_from_source, refresh_manga, get_read_history, get_last_read_chapter, fetch_popular_manga, fetch_latest_manga, fetch_search_manga);
library_manga_fragment!(get_category_manga, get_library_manga_with_title);
source_fragment!(get_manga, get_mangas, get_release_schedule, refresh_manga, get_category_manga, get_library_manga_with_title, get_source_list, get_source);
