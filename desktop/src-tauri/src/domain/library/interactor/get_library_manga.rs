use crate::core::flow::forward_interactor;
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::model::manga::Manga;

forward_interactor! {
    GetLibraryManga(library_repository: LibraryRepository)
    fn() -> Vec<Manga> = get_library_manga(),
    "Failed to get library manga"
}
