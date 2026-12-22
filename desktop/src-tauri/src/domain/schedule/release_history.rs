use serde::Serialize;

use crate::domain::manga::model::manga::Manga;

#[derive(Debug, Clone, Serialize, specta::Type)]
pub struct ReleaseHistory {
    pub manga: Manga,
    pub upload_dates: Vec<i64>,
    pub latest_upload: Option<i64>,
    pub ani_list_id: Option<i64>,
    pub category_ids: Vec<i64>,
}
