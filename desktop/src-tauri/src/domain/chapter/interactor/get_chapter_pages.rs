use crate::core::flow::forward_interactor;
use crate::domain::chapter::service::chapter_repository::ChapterRepository;

forward_interactor! {
    GetChapterPages(chapter_repository: ChapterRepository)
    fn(chapter_id: i64) -> Vec<String> = get_pages(chapter_id),
    "Failed to get pages for {chapter_id}"
}
