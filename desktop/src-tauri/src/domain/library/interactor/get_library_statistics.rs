use crate::core::flow::forward_interactor;
use crate::domain::library::model::library_statistics::LibraryStatistics;
use crate::domain::library::service::library_repository::LibraryRepository;

forward_interactor! {
    GetLibraryStatistics(library_repository: LibraryRepository)
    fn() -> LibraryStatistics = get_statistics(),
    "Failed to get library statistics"
}
