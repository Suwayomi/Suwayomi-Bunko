use crate::core::flow::forward_interactor;
use crate::domain::manga::model::manga::Manga;
use crate::domain::manga::service::manga_repository::MangaRepository;

forward_interactor! {
    GetManga(manga_repository: MangaRepository)
    fn(manga_id: i64) -> Manga = get_manga(manga_id),
    "Failed to get manga {manga_id}"
}
