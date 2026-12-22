use crate::core::flow::forward_interactor;
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::model::manga::Manga;

forward_interactor! {
    GetLibraryMangaFromSource(library_repository: LibraryRepository)
    fn(source_id: &str) -> Vec<Manga> = get_library_manga_from_source(source_id),
    "Failed to get library manga from source {source_id}"
}
