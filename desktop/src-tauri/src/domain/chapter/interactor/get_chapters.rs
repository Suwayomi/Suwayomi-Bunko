use crate::core::flow::forward_interactor;
use crate::domain::chapter::model::chapter::Chapter;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;

forward_interactor! {
    GetChapters(chapter_repository: ChapterRepository)
    fn(manga_id: i64) -> Vec<Chapter> = get_chapters(manga_id),
    "Failed to get chapters for {manga_id}"
}
