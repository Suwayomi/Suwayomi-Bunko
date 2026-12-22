use crate::core::flow::forward_interactor;
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::manga::model::manga::Manga;

forward_interactor! {
    GetMangaListFromCategory(category_repository: CategoryRepository)
    fn(category_id: i64) -> Vec<Manga> = get_manga_from_category(category_id),
    "Failed to get manga list from category {category_id}"
}
