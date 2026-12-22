use std::sync::Arc;

use crate::events::{Hub, LibraryChanged};

pub struct ServerListeners {
    events: Arc<Hub>,
}

impl ServerListeners {
    pub fn new(events: Arc<Hub>) -> Self {
        Self { events }
    }

    pub fn update_manga(&self, ids: impl IntoIterator<Item = i64>) {
        let ids: Vec<i64> = ids.into_iter().filter(|id| *id >= 0).collect();
        if ids.is_empty() {
            return;
        }
        self.events.publish(LibraryChanged::Manga { ids });
    }

    pub fn update_category_manga(&self, id: i64) {
        self.events.publish(LibraryChanged::CategoryManga { ids: vec![id] });
    }

    pub fn update_library(&self) {
        self.events.publish(LibraryChanged::All);
    }
}
