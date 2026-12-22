use crate::core::flow::Flow;
use crate::domain::manga::model::manga::Manga;
use crate::domain::base::meta_key::MetaKey;

pub trait MangaRepository: Send + Sync {
    fn get_manga(&self, manga_id: i64) -> Flow<'_, Manga>;

    fn get_mangas(&self, manga_ids: Vec<i64>) -> Flow<'_, Vec<Manga>>;

    fn refresh_manga(&self, manga_id: i64) -> Flow<'_, Manga>;

    fn update_manga_meta(&self, manga_id: i64, key: MetaKey, value: String) -> Flow<'_, ()>;

    fn delete_manga_meta(&self, manga_id: i64, key: MetaKey) -> Flow<'_, ()>;
}
