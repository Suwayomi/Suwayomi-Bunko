use crate::core::flow::forward_interactor;
use crate::domain::manga::model::manga::Manga;
use crate::domain::manga::service::manga_repository::MangaRepository;

forward_interactor! {
    GetMangas(manga_repository: MangaRepository)
    fn(manga_ids: &[i64]) -> Vec<Manga> = get_mangas(manga_ids.to_vec()),
    "Failed to get titles {manga_ids:?}"
}
