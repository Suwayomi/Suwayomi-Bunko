use std::sync::Arc;

use crate::core::flow::{logged, Flow};
use crate::domain::library::service::library_repository::LibraryRepository;
use crate::domain::manga::interactor::find_migration_match::without_brackets;
use crate::domain::manga::model::manga::Manga;
use crate::error::AppResult;

pub struct GetDuplicateLibraryManga {
    library_repository: Arc<dyn LibraryRepository>,
}

impl GetDuplicateLibraryManga {
    pub fn new(library_repository: Arc<dyn LibraryRepository>) -> Self {
        Self { library_repository }
    }

    pub async fn r#await(&self, manga_id: i64, title: &str) -> AppResult<Vec<Manga>> {
        logged(self.as_flow(manga_id, title), || format!("Failed to find library duplicates of {title}({manga_id})")).await
    }

    pub fn as_flow(&self, manga_id: i64, title: &str) -> Flow<'_, Vec<Manga>> {
        let search = search_title(title);
        Box::pin(async move {
            if search.is_empty() {
                return Ok(Vec::new());
            }
            let found = self.library_repository.get_library_manga_with_title(search).await?;
            Ok(found.into_iter().filter(|manga| manga.id != manga_id).collect())
        })
    }
}

fn search_title(title: &str) -> String {
    without_brackets(title).split_whitespace().collect::<Vec<_>>().join(" ").trim_matches(|c: char| !c.is_alphanumeric()).to_owned()
}

#[cfg(test)]
mod tests {
    use super::search_title;

    #[test]
    fn drops_bracketed_parts_and_edge_punctuation() {
        assert_eq!(search_title("Berserk (Official Colored) [Digital]"), "Berserk");
        assert_eq!(search_title("  One   Piece!! "), "One Piece");
        assert_eq!(search_title("Re:Zero (Light Novel"), "Re:Zero (Light Novel");
        assert_eq!(search_title("a (b [c] d) e"), "a e");
        assert_eq!(search_title("Title 【Official】 {Digital}"), "Title");
        assert_eq!(search_title("[Oneshot]"), "");
        assert_eq!(search_title("「Kanji」 タイトル"), "Kanji」 タイトル");
    }
}
