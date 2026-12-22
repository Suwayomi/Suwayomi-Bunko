use crate::core::flow::Flow;
use crate::domain::category::model::category::{Category, MangaCategories};
use crate::domain::manga::model::manga::Manga;

pub trait CategoryRepository: Send + Sync {
    fn get_manga_categories(&self, manga_id: i64) -> Flow<'_, Vec<Category>>;

    fn get_categories_of(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<MangaCategories>>;

    fn update_mangas_categories(&self, manga_ids: Vec<i64>, add: Vec<i64>, remove: Vec<i64>) -> Flow<'_, ()>;

    fn get_categories(&self) -> Flow<'_, Vec<Category>>;

    fn create_category(&self, name: String) -> Flow<'_, Category>;

    fn modify_category(&self, category_id: i64, name: String) -> Flow<'_, ()>;

    fn reorder_category(&self, category_id: i64, position: i32) -> Flow<'_, Vec<Category>>;

    fn delete_category(&self, category_id: i64) -> Flow<'_, ()>;

    fn get_manga_from_category(&self, category_id: i64) -> Flow<'_, Vec<Manga>>;
}
