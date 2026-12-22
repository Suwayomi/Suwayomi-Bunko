use crate::core::flow::forward_interactor;
use crate::domain::category::model::category::MangaCategories;
use crate::domain::category::service::category_repository::CategoryRepository;

forward_interactor! {
    GetMangasCategories(category_repository: CategoryRepository)
    fn(manga_ids: &[i64]) -> Vec<MangaCategories> = get_categories_of(manga_ids.to_vec()),
    "Failed to get categories for {manga_ids:?}"
}
