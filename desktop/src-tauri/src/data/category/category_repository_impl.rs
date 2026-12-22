use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::scalars::long_string_scalar::int;
use crate::data::graphql::{
    create_category, delete_category, get_categories, get_category_manga, get_manga_categories,
    get_mangas_categories, modify_category, reorder_categories, update_mangas_categories,
    CreateCategory, DeleteCategory, GetCategories, GetCategoryManga, GetMangaCategories,
    GetMangasCategories, ModifyCategory, ReorderCategories, UpdateMangasCategories,
};
use crate::data::manga::manga_repository_impl::{SharedSources, ToLibraryManga};
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::category::model::category::{Category, CategoryMeta, MangaCategories};
use crate::domain::category::service::category_repository::CategoryRepository;
use crate::domain::manga::model::manga::Manga;

pub struct CategoryRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl CategoryRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

impl CategoryRepository for CategoryRepositoryImpl {
    fn get_manga_categories(&self, manga_id: i64) -> Flow<'_, Vec<Category>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetMangaCategories>(get_manga_categories::Variables { id: manga_id }).await?;
            Ok(data.manga.categories.nodes.into_iter().map(|c| c.to_category()).collect())
        })
    }

    fn get_categories_of(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<MangaCategories>> {
        Box::pin(async move {
            if manga_ids.is_empty() {
                return Ok(Vec::new());
            }
            let data = self.apollo_client.query::<GetMangasCategories>(get_mangas_categories::Variables { ids: manga_ids }).await?;
            Ok(data
                .mangas
                .nodes
                .into_iter()
                .map(|m| MangaCategories { manga_id: m.id, categories: m.categories.nodes.into_iter().map(|c| c.to_category()).collect() })
                .collect())
        })
    }

    fn update_mangas_categories(&self, manga_ids: Vec<i64>, add: Vec<i64>, remove: Vec<i64>) -> Flow<'_, ()> {
        Box::pin(async move {
            let variables = update_mangas_categories::Variables { ids: manga_ids, add, remove };
            let data = self.apollo_client.mutation::<UpdateMangasCategories>(variables).await?;
            data.update_mangas_categories.map(|_| ()).answered("change the categories")
        })
    }

    fn get_categories(&self) -> Flow<'_, Vec<Category>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetCategories>(get_categories::Variables).await?;
            Ok(listed(data.categories.nodes.into_iter().map(|c| c.to_category())))
        })
    }

    fn create_category(&self, name: String) -> Flow<'_, Category> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<CreateCategory>(create_category::Variables { name }).await?;
            let created = data.create_category.answered("create the category")?;
            Ok(created.category.to_category())
        })
    }

    fn modify_category(&self, category_id: i64, name: String) -> Flow<'_, ()> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<ModifyCategory>(modify_category::Variables { id: category_id, name }).await?;
            data.update_category.map(|_| ()).answered("rename the category")
        })
    }

    fn reorder_category(&self, category_id: i64, position: i32) -> Flow<'_, Vec<Category>> {
        Box::pin(async move {
            let variables = reorder_categories::Variables { id: category_id, position: i64::from(position) };
            let data = self.apollo_client.mutation::<ReorderCategories>(variables).await?;
            let moved = data.update_category_order.answered("move the category")?;
            Ok(listed(moved.categories.into_iter().map(|c| c.to_category())))
        })
    }

    fn delete_category(&self, category_id: i64) -> Flow<'_, ()> {
        Box::pin(async move {
            let data = self.apollo_client.mutation::<DeleteCategory>(delete_category::Variables { category_id }).await?;
            data.delete_category.map(|_| ()).answered("delete the category")
        })
    }

    fn get_manga_from_category(&self, category_id: i64) -> Flow<'_, Vec<Manga>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetCategoryManga>(get_category_manga::Variables { category_id }).await?;
            let mut sources = SharedSources::default();
            Ok(data.category.mangas.nodes.into_iter().map(|m| m.to_manga(&mut sources)).filter(|m| m.in_library).collect())
        })
    }
}

trait ToCategory {
    fn to_category(self) -> Category;
}

macro_rules! category_fragment {
    ($($module:ident),+) => {$(
        impl ToCategory for $module::CategoryFragment {
            fn to_category(self) -> Category {
                Category {
                    id: self.id,
                    order: int(self.order),
                    name: self.name,
                    default: self.default,
                    meta: CategoryMeta::default(),
                    size: int(self.mangas.total_count),
                }
            }
        }
    )+};
}

category_fragment!(get_categories, get_manga_categories, get_mangas_categories, create_category, reorder_categories);

fn listed(categories: impl Iterator<Item = Category>) -> Vec<Category> {
    categories.filter(|c| !(c.id == Category::DEFAULT_ID && c.size == 0)).collect()
}
