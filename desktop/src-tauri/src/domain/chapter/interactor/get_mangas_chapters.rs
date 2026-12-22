use crate::core::flow::forward_interactor;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;

forward_interactor! {
    GetMangasChapters(chapter_repository: ChapterRepository)
    fn(manga_ids: &[i64]) -> Vec<Chapter> = get_chapters_of(manga_ids.to_vec()),
    "Failed to get chapters for {manga_ids:?}"
}
