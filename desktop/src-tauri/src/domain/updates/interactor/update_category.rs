use crate::core::flow::forward_interactor;
use crate::domain::updates::service::updates_repository::UpdatesRepository;

forward_interactor! {
    UpdateCategory(updates_repository: UpdatesRepository)
    fn(category_id: i64) -> () = update_category(category_id),
    "Failed to update category {category_id}"
}
