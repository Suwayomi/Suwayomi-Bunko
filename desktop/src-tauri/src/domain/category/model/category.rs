use serde::Serialize;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct Category {
    pub id: i64,
    pub order: i32,
    pub name: String,
    pub default: bool,
    pub meta: CategoryMeta,
    pub size: i32,
}

impl Category {
    pub const DEFAULT_ID: i64 = 0;
}

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct MangaCategories {
    pub manga_id: i64,
    pub categories: Vec<Category>,
}

#[derive(Debug, Clone, Default, Serialize, specta::Type)]
pub struct CategoryMeta {
    pub example: i32,
}
