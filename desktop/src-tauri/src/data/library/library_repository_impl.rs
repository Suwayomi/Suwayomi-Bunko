use std::sync::Arc;

use crate::core::flow::Flow;
use futures_util::StreamExt;

use crate::core::flow::StreamFlow;
use crate::data::graphql::{
    get_library_manga, get_library_manga_from_source, get_library_manga_with_title, get_library_statistics, get_release_schedule, GetReleaseSchedule, library_update_status_changed, set_manga_in_library,
    set_mangas_in_library, GetLibraryManga, GetLibraryMangaFromSource, GetLibraryMangaWithTitle, GetLibraryStatistics, LibraryUpdateStatusChanged,
    SetMangaInLibrary, SetMangasInLibrary,
};
use crate::domain::library::model::library_statistics::LibraryStatistics;
use crate::domain::source::model::source::LOCAL_SOURCE_ID;
use crate::domain::library::model::updater_jobs_info::UpdaterJobsInfo;
use crate::data::manga::manga_repository_impl::{SharedSources, ToLibraryManga, ToManga};
use crate::domain::schedule::release_history::ReleaseHistory;
use crate::data::scalars::long_string_scalar::{int, LongString};
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::model::manga::Manga;
use crate::domain::category::model::category::Category;

pub struct LibraryRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl LibraryRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl LibraryRepository for LibraryRepositoryImpl {
    fn add_manga_to_library(&self, manga_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = set_manga_in_library::Variables { id: manga_id, in_library: true };
            self.apollo_client.mutation::<SetMangaInLibrary>(variables).await?;
            Ok(())
        })
    }

    fn remove_manga_from_library(&self, manga_ids: Vec<i64>) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = set_mangas_in_library::Variables { ids: manga_ids, in_library: false };
            self.apollo_client.mutation::<SetMangasInLibrary>(variables).await?;
            Ok(())
        })
    }

    fn get_library_manga(&self) -> Flow<'_, Vec<Manga>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetLibraryManga>(get_library_manga::Variables {}).await?;
            Ok(data
                .mangas
                .nodes
                .into_iter()
                .map(|node| {
                    let latest_upload_at = node.latest_uploaded_chapter.map(|c| c.upload_date.0);
                    Manga { latest_upload_at, ..node.manga_fragment.to_manga(None) }
                })
                .filter(|manga| manga.in_library)
                .collect())
        })
    }

    fn get_library_manga_from_source(&self, source_id: &str) -> Flow<'_, Vec<Manga>> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let variables = get_library_manga_from_source::Variables { source_id: source_id? };
            let data = self.apollo_client.query::<GetLibraryMangaFromSource>(variables).await?;
            Ok(data
                .mangas
                .nodes
                .into_iter()
                .map(|node| {
                    let latest_upload_at = node.latest_uploaded_chapter.map(|c| c.upload_date.0);
                    Manga { latest_upload_at, ..node.manga_fragment.to_manga(None) }
                })
                .filter(|manga| manga.in_library)
                .collect())
        })
    }

    fn get_library_manga_with_title(&self, title: String) -> Flow<'_, Vec<Manga>> {
        Box::pin(async move {
            let variables = get_library_manga_with_title::Variables { title };
            let data = self.apollo_client.query::<GetLibraryMangaWithTitle>(variables).await?;
            let mut sources = SharedSources::default();
            Ok(data.mangas.nodes.into_iter().map(|node| node.to_manga(&mut sources)).collect())
        })
    }

    fn get_release_history(&self, since: i64) -> Flow<'_, Vec<ReleaseHistory>> {
        Box::pin(async move {
            let variables = get_release_schedule::Variables { since: LongString(since) };
            let data = self.apollo_client.query::<GetReleaseSchedule>(variables).await?;
            let mut sources = SharedSources::default();
            let mut uploads: std::collections::HashMap<i64, Vec<i64>> = std::collections::HashMap::new();
            for chapter in data.chapters.nodes {
                uploads.entry(chapter.manga_id).or_default().push(chapter.upload_date.0);
            }
            Ok(data
                .mangas
                .nodes
                .into_iter()
                .map(|node| {
                    let id = node.manga_fragment.id;
                    let category_ids: Vec<i64> = node.categories.nodes.iter().map(|c| c.id).collect();
                    ReleaseHistory {
                        upload_dates: uploads.remove(&id).unwrap_or_default(),
                        latest_upload: node.latest_uploaded_chapter.map(|c| c.upload_date.0).filter(|&at| at > 0),
                        ani_list_id: node.track_records.nodes.iter().find_map(|t| ani_list_id(t.remote_id.0, &t.remote_url)),
                        category_ids: if category_ids.is_empty() { vec![Category::DEFAULT_ID] } else { category_ids },
                        manga: node.manga_fragment.to_manga(node.source.map(|s| sources.share(s))),
                    }
                })
                .collect())
        })
    }

    fn get_statistics(&self) -> Flow<'_, LibraryStatistics> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetLibraryStatistics>(get_library_statistics::Variables).await?;
            let mangas = data.mangas.nodes.into_iter().map(StatisticsManga::of).collect::<Vec<_>>();
            let categories = data
                .categories
                .nodes
                .into_iter()
                .map(|c| {
                    let mode = match c.include_in_update {
                        get_library_statistics::IncludeOrExclude::INCLUDE => UpdateMode::Include,
                        get_library_statistics::IncludeOrExclude::EXCLUDE => UpdateMode::Exclude,
                        _ => UpdateMode::Unset,
                    };
                    (c.id, mode)
                })
                .collect::<Vec<_>>();
            let settings = data.settings;
            let exclusions = UpdateExclusions {
                completed: settings.exclude_completed,
                not_started: settings.exclude_not_started,
                unread: settings.exclude_unread_chapters || settings.exclude_entry_with_unread_chapters,
            };
            Ok(library_statistics(&mangas, &categories, exclusions))
        })
    }

    fn library_update_subscription(&self) -> StreamFlow<'_, UpdaterJobsInfo> {
            Box::pin(self.apollo_client.subscription::<LibraryUpdateStatusChanged>(library_update_status_changed::Variables).map(|response| {
                let info = response?.library_update_status_changed.jobs_info;
                Ok(UpdaterJobsInfo {
                    finished_jobs: int(info.finished_jobs),
                    is_running: info.is_running,
                    skipped_categories_count: int(info.skipped_categories_count),
                    skipped_mangas_count: int(info.skipped_mangas_count),
                    total_jobs: int(info.total_jobs),
                })
            }))
    }
}

#[derive(Debug, Clone, Default)]
struct StatisticsManga {
    completed: bool,
    local: bool,
    always_update: bool,
    unread: i64,
    downloads: i64,
    chapters: i64,
    last_read_at: i64,
    categories: Vec<i64>,
    tracks: Vec<(i64, Option<f64>)>,
}

impl StatisticsManga {
    fn of(node: get_library_statistics::GetLibraryStatisticsMangasNodes) -> Self {
        Self {
            completed: matches!(node.status, get_library_statistics::MangaStatus::COMPLETED),
            local: node.source_id.to_string() == LOCAL_SOURCE_ID,
            always_update: matches!(node.update_strategy, get_library_statistics::UpdateStrategy::ALWAYS_UPDATE),
            unread: node.unread_count,
            downloads: node.download_count,
            chapters: node.chapters.total_count,
            last_read_at: node.last_read_chapter.map_or(0, |c| c.last_read_at.0),
            categories: node.categories.nodes.into_iter().map(|c| c.id).collect(),
            tracks: node
                .track_records
                .nodes
                .into_iter()
                .map(|t| (t.tracker_id, track_score(&t.tracker.scores, &t.display_score)))
                .collect(),
        }
    }

    fn is_started(&self) -> bool {
        self.chapters > self.unread || self.last_read_at > 0
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum UpdateMode {
    Include,
    Exclude,
    Unset,
}

#[derive(Debug, Clone, Copy, Default)]
struct UpdateExclusions {
    completed: bool,
    not_started: bool,
    unread: bool,
}

fn track_score(scale: &[String], display: &str) -> Option<f64> {
    let index = scale.iter().position(|s| s == display)?;
    (index > 0 && scale.len() >= 2).then(|| index as f64 * 10.0 / (scale.len() - 1) as f64)
}

fn ani_list_id(remote_id: i64, remote_url: &str) -> Option<i64> {
    remote_url.contains("anilist.co").then_some(remote_id)
}

fn library_statistics(mangas: &[StatisticsManga], categories: &[(i64, UpdateMode)], exclusions: UpdateExclusions) -> LibraryStatistics {
    let count = |f: &dyn Fn(&StatisticsManga) -> bool| int(mangas.iter().filter(|m| f(m)).count());
    let sum = |f: &dyn Fn(&StatisticsManga) -> i64| int(mangas.iter().map(f).sum::<i64>());
    let scores = mangas.iter().flat_map(|m| m.tracks.iter().filter_map(|t| t.1)).collect::<Vec<_>>();
    let mut trackers = mangas.iter().flat_map(|m| m.tracks.iter().map(|t| t.0)).collect::<Vec<_>>();
    trackers.sort_unstable();
    trackers.dedup();
    LibraryStatistics {
        in_library: int(mangas.len()),
        completed: count(&|m| m.completed && m.chapters > 0 && m.unread == 0),
        in_global_update: global_update_count(mangas, categories, exclusions),
        started: count(&|m| m.is_started()),
        local: count(&|m| m.local),
        total_chapters: sum(&|m| m.chapters),
        read_chapters: sum(&|m| (m.chapters - m.unread).max(0)),
        downloaded_chapters: sum(&|m| m.downloads),
        tracked_entries: count(&|m| !m.tracks.is_empty()),
        mean_score: (!scores.is_empty()).then(|| scores.iter().sum::<f64>() / scores.len() as f64),
        trackers_used: int(trackers.len()),
    }
}

fn global_update_count(mangas: &[StatisticsManga], categories: &[(i64, UpdateMode)], exclusions: UpdateExclusions) -> i32 {
    let of = |mode: UpdateMode| categories.iter().filter(move |c| c.1 == mode).map(|c| c.0);
    let excluded = of(UpdateMode::Exclude).collect::<Vec<_>>();
    let mut updated = of(UpdateMode::Include).collect::<Vec<_>>();
    if updated.is_empty() {
        updated = of(UpdateMode::Unset).collect();
    }
    let counted = mangas.iter().filter(|manga| {
        let ids = if manga.categories.is_empty() { vec![Category::DEFAULT_ID] } else { manga.categories.clone() };
        ids.iter().any(|id| updated.contains(id))
            && !ids.iter().any(|id| excluded.contains(id))
            && manga.always_update
            && !(exclusions.completed && manga.completed)
            && !(exclusions.not_started && !manga.is_started())
            && !(exclusions.unread && manga.unread > 0)
    });
    int(counted.count())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn manga(f: impl FnOnce(&mut StatisticsManga)) -> StatisticsManga {
        let mut m = StatisticsManga { always_update: true, chapters: 10, unread: 10, ..Default::default() };
        f(&mut m);
        m
    }

    #[test]
    fn scores_map_onto_ten_and_skip_the_unset_first_entry() {
        let scale = ["-", "1", "2", "3", "4", "5"].map(String::from);
        assert_eq!(track_score(&scale, "5"), Some(10.0));
        assert_eq!(track_score(&scale, "1"), Some(2.0));
        assert_eq!(track_score(&scale, "-"), None);
        assert_eq!(track_score(&scale, "9"), None);
        assert_eq!(track_score(&["-".to_owned()], "-"), None);
    }

    #[test]
    fn statistics_count_like_bunko() {
        let mangas = vec![
            manga(|m| (m.completed, m.unread, m.downloads) = (true, 0, 4)),
            manga(|m| (m.last_read_at, m.categories, m.local) = (5, vec![2], true)),
            manga(|m| (m.categories, m.tracks) = (vec![3], vec![(1, Some(8.0)), (2, Some(6.0))])),
            manga(|m| (m.always_update, m.tracks) = (false, vec![(1, None)])),
        ];
        let categories = [(0, UpdateMode::Unset), (2, UpdateMode::Unset), (3, UpdateMode::Exclude)];
        let stats = library_statistics(&mangas, &categories, UpdateExclusions::default());
        assert_eq!(stats.in_library, 4);
        assert_eq!(stats.completed, 1);
        assert_eq!(stats.started, 2);
        assert_eq!(stats.local, 1);
        assert_eq!(stats.total_chapters, 40);
        assert_eq!(stats.read_chapters, 10);
        assert_eq!(stats.downloaded_chapters, 4);
        assert_eq!(stats.tracked_entries, 2);
        assert_eq!(stats.trackers_used, 2);
        assert_eq!(stats.mean_score, Some(7.0));
        assert_eq!(stats.in_global_update, 2);

        let included = [(0, UpdateMode::Unset), (2, UpdateMode::Include)];
        assert_eq!(global_update_count(&mangas, &included, UpdateExclusions::default()), 1);
        let strict = UpdateExclusions { completed: true, not_started: true, unread: true };
        assert_eq!(global_update_count(&mangas, &categories, strict), 0);
    }
}
