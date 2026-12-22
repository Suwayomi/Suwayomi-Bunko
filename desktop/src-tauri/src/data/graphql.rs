#![allow(clippy::all, non_camel_case_types, dead_code)]

use graphql_client::GraphQLQuery;

pub use super::scalars::long_string_scalar::{Cursor, Duration, LongString, Upload};

include!(concat!(env!("OUT_DIR"), "/operations.rs"));

macro_rules! operation {
    ($name:ident, $file:literal) => {
        #[derive(GraphQLQuery)]
        #[graphql(
            schema_path = "graphql/schema.graphqls",
            query_path = $file,
            response_derives = "Debug, Clone",
            variables_derives = "Debug, Clone"
        )]
        pub struct $name;
    };
}

macro_rules! operations {
    ($($name:ident,)+) => {
        $(with_operation_file!(operation, $name);)+
    };
}

operations! {
    Login,
    RefreshAccessToken,
    AboutServer,
    ClearServerCache,
    AllSettings,
    SetSettings,
    GetSyncSettings,
    SetSyncSettings,
    LastSyncStatus,
    StartSync,
    GetTrackers,
    GetMangaTrackRecords,
    SearchTracker,
    BindTrack,
    TrackProgress,
    UpdateTrack,
    UnbindTrack,
    LoginTrackerOAuth,
    LoginTrackerCredentials,
    LogoutTracker,
    ValidateBackup,
    RestoreBackup,
    RestoreStatus,
    CreateBackup,
    GetCategories,
    GetCategoryManga,
    CreateCategory,
    ModifyCategory,
    ReorderCategories,
    GetMangasCategories,
    UpdateMangasCategories,
    DeleteCategory,
    GetMangaCategories,
    GetManga,
    GetMangas,
    RefreshManga,
    SetMangaMeta,
    DeleteMangaMeta,
    SetMangaInLibrary,
    SetMangasInLibrary,
    GetLibraryManga,
    GetLibraryMangaFromSource,
    GetLibraryMangaWithTitle,
    GetLibraryStatistics,
    GetReleaseSchedule,
    LibraryUpdateStatusChanged,
    UpdateLibrary,
    UpdateCategory,
    StopUpdate,
    GetMangaChapters,
    GetMangasChapters,
    UpdateChapter,
    UpdateChapters,
    UpdateChapterTracked,
    UpdateChaptersTracked,
    UpdateChapterMeta,
    FetchChapters,
    FetchChapterPages,
    EnqueueChapterDownload,
    StartDownloader,
    StopDownloader,
    ClearDownloader,
    DequeueChapterDownload,
    ReorderChapterDownload,
    EnqueueChapterDownloads,
    DownloadStatusChanged,
    DownloadStatus,
    DeleteDownloadedChapter,
    DeleteDownloadedChapters,
    GetReadHistory,
    GetLastReadChapter,
    GetGlobalMeta,
    SetGlobalMeta,
    GetSourceList,
    GetSource,
    FetchPopularManga,
    FetchLatestManga,
    FetchSearchManga,
    GetSourceFilters,
    GetSourcePreferences,
    SetSourceSetting,
    FetchExtensions,
    InstallExtension,
    InstallExternalExtension,
    UninstallExtension,
    UpdateExtension,
}
