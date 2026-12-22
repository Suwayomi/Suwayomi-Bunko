use crate::core::flow::forward_interactor;
use crate::domain::category::model::category::Category;
use crate::domain::category::service::category_repository::CategoryRepository;

forward_interactor! {
    GetMangaCategories(category_repository: CategoryRepository)
    fn(manga_id: i64) -> Vec<Category> = get_manga_categories(manga_id),
    "Failed to get categories for {manga_id}"
}
