use crate::core::flow::forward_interactor;
use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetLatestManga(source_repository: SourceRepository)
    fn(source_id: &str, page: i32) -> MangaPage = get_latest_manga(source_id, page),
    "Failed to get latest manga from {source_id} on page {page}"
}
