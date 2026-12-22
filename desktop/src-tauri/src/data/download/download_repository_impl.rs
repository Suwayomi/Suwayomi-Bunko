use std::sync::Arc;

use futures_util::StreamExt;

use crate::core::flow::{Flow, StreamFlow};
use crate::data::graphql::{
    clear_downloader, dequeue_chapter_download, download_status, download_status_changed, enqueue_chapter_download,
    enqueue_chapter_downloads, reorder_chapter_download, start_downloader, stop_downloader, ClearDownloader,
    DequeueChapterDownload, DownloadStatus as DownloadStatusQuery, DownloadStatusChanged, EnqueueChapterDownload,
    EnqueueChapterDownloads, ReorderChapterDownload, StartDownloader, StopDownloader,
};
use crate::data::scalars::long_string_scalar::int;
use crate::data::util::apollo_utils::ApolloClient;
use crate::data::graphql::download_status_changed::DownloadUpdateType as GraphQLDownloadUpdateType;
use crate::domain::download::model::download_chapter::{DownloadChapter, DownloadManga, DownloadQueueItem};
use crate::domain::download::model::download_state::DownloadState;
use crate::domain::download::model::download_status::DownloadStatus;
use crate::domain::download::model::download_update::{DownloadUpdate, DownloadUpdateType};
use crate::domain::download::model::download_updates::DownloadUpdates;
use crate::domain::download::model::downloader_status::DownloaderState;
use crate::domain::download::service::download_repository::DownloadRepository;

const MAX_UPDATES_PER_MESSAGE: i64 = 30;

pub struct DownloadRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl DownloadRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl DownloadRepository for DownloadRepositoryImpl {
    fn start_downloading(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<StartDownloader>(start_downloader::Variables).await?;
            Ok(())
        })
    }

    fn stop_downloading(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<StopDownloader>(stop_downloader::Variables).await?;
            Ok(())
        })
    }

    fn clear_download_queue(&self) -> Flow<'_, ()> {
        Box::pin(async move {
            self.apollo_client.mutation::<ClearDownloader>(clear_downloader::Variables).await?;
            Ok(())
        })
    }

    fn queue_chapter_download(&self, chapter_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = enqueue_chapter_download::Variables { id: chapter_id };
            self.apollo_client.mutation::<EnqueueChapterDownload>(variables).await?;
            Ok(())
        })
    }

    fn stop_chapter_download(&self, chapter_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = dequeue_chapter_download::Variables { id: chapter_id };
            self.apollo_client.mutation::<DequeueChapterDownload>(variables).await?;
            Ok(())
        })
    }

    fn reorder_chapter_download(&self, chapter_id: i64, to: i32) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = reorder_chapter_download::Variables { chapter_id, to: i64::from(to) };
            self.apollo_client.mutation::<ReorderChapterDownload>(variables).await?;
            Ok(())
        })
    }

    fn batch_download(&self, chapter_ids: Vec<i64>) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = enqueue_chapter_downloads::Variables { ids: chapter_ids };
            self.apollo_client.mutation::<EnqueueChapterDownloads>(variables).await?;
            Ok(())
        })
    }

    fn download_subscription(&self) -> StreamFlow<'_, DownloadUpdates> {
            let variables = download_status_changed::Variables { max_updates: Some(MAX_UPDATES_PER_MESSAGE) };
            Box::pin(self.apollo_client.subscription::<DownloadStatusChanged>(variables).map(|response| {
                let data = response?.download_status_changed;
                Ok(DownloadUpdates {
                    initial: data.initial.map(|initial| initial.into_iter().map(changed::item).collect()),
                    omitted_updates: data.omitted_updates,
                    state: changed::downloader_state(data.state),
                    updates: Some(
                        data.updates
                            .into_iter()
                            .map(|update| DownloadUpdate {
                                r#type: update_type(update.type_),
                                download: Some(changed::item(update.download)),
                            })
                            .collect(),
                    ),
                })
            }))
    }

    fn download_status(&self) -> Flow<'_, DownloadStatus> {
        Box::pin(async move {
            let data = self.apollo_client.query::<DownloadStatusQuery>(download_status::Variables).await?.download_status;
            Ok(DownloadStatus {
                status: status::downloader_state(data.state),
                queue: data.queue.into_iter().map(status::item).collect(),
            })
        })
    }
}

macro_rules! download_fragment {
    ($name:ident, $module:ident) => {
        mod $name {
            use super::*;
            use crate::data::graphql::$module::{DownloadFragment, DownloadState as GraphQLDownloadState, DownloaderState as GraphQLDownloaderState};

            pub fn item(fragment: DownloadFragment) -> DownloadQueueItem {
                DownloadQueueItem {
                    position: int(fragment.position),
                    progress: fragment.progress as f32,
                    state: match fragment.state {
                        GraphQLDownloadState::QUEUED => DownloadState::Queued,
                        GraphQLDownloadState::DOWNLOADING => DownloadState::Downloading,
                        GraphQLDownloadState::FINISHED => DownloadState::Finished,
                        GraphQLDownloadState::ERROR | GraphQLDownloadState::Other(_) => DownloadState::Error,
                    },
                    tries: int(fragment.tries),
                    chapter: DownloadChapter {
                        id: fragment.chapter.id,
                        name: fragment.chapter.name,
                        page_count: int(fragment.chapter.page_count),
                    },
                    manga: DownloadManga {
                        id: fragment.manga.id,
                        title: fragment.manga.title,
                        thumbnail_url: fragment.manga.thumbnail_url,
                        thumbnail_url_last_fetched: fragment.manga.thumbnail_url_last_fetched.map_or(0, i64::from),
                    },
                }
            }

            pub fn downloader_state(state: GraphQLDownloaderState) -> DownloaderState {
                match state {
                    GraphQLDownloaderState::STARTED => DownloaderState::Started,
                    GraphQLDownloaderState::STOPPED | GraphQLDownloaderState::Other(_) => DownloaderState::Stopped,
                }
            }
        }
    };
}

download_fragment!(changed, download_status_changed);
download_fragment!(status, download_status);

fn update_type(kind: GraphQLDownloadUpdateType) -> Option<DownloadUpdateType> {
    match kind {
        GraphQLDownloadUpdateType::QUEUED => Some(DownloadUpdateType::Queued),
        GraphQLDownloadUpdateType::DEQUEUED => Some(DownloadUpdateType::Dequeued),
        GraphQLDownloadUpdateType::PAUSED => Some(DownloadUpdateType::Paused),
        GraphQLDownloadUpdateType::STOPPED => Some(DownloadUpdateType::Stopped),
        GraphQLDownloadUpdateType::PROGRESS => Some(DownloadUpdateType::Progress),
        GraphQLDownloadUpdateType::FINISHED => Some(DownloadUpdateType::Finished),
        GraphQLDownloadUpdateType::ERROR => Some(DownloadUpdateType::Error),
        GraphQLDownloadUpdateType::POSITION => Some(DownloadUpdateType::Position),
        GraphQLDownloadUpdateType::Other(_) => None,
    }
}
