use crate::core::flow::Flow;

pub trait UpdatesRepository: Send + Sync {
    fn update_library(&self) -> Flow<'_, ()>;

    fn update_category(&self, category_id: i64) -> Flow<'_, ()>;

    fn stop_update(&self) -> Flow<'_, ()>;
}
