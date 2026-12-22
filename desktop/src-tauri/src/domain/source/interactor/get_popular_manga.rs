use crate::core::flow::forward_interactor;
use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::service::source_repository::SourceRepository;

forward_interactor! {
    GetPopularManga(source_repository: SourceRepository)
    fn(source_id: &str, page: i32) -> MangaPage = get_popular_manga(source_id, page),
    "Failed to get popular manga from {source_id} on page {page}"
}
