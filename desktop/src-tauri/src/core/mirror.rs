use tokio::sync::watch;

use crate::state::AppSettings;

pub struct Mirror<T> {
    values: watch::Sender<T>,
    of: fn(&AppSettings) -> T,
}

impl<T: PartialEq> Mirror<T> {
    pub fn new(settings: &AppSettings, of: fn(&AppSettings) -> T) -> Self {
        Self { values: watch::Sender::new(of(settings)), of }
    }

    pub fn update(&self, settings: &AppSettings) -> bool {
        let next = (self.of)(settings);
        self.values.send_if_modified(|current| {
            if *current == next {
                return false;
            }
            *current = next;
            true
        })
    }

    pub fn read<R>(&self, pick: impl FnOnce(&T) -> R) -> R {
        pick(&self.values.borrow())
    }

    pub fn subscribe(&self) -> watch::Receiver<T> {
        self.values.subscribe()
    }
}

impl<T: PartialEq + Clone> Mirror<T> {
    pub fn get(&self) -> T {
        self.values.borrow().clone()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn follows_its_settings_and_tells_only_of_changes() {
        let mut settings = AppSettings::default();
        let mirror = Mirror::new(&settings, |s| s.incognito);
        let changes = mirror.subscribe();
        assert!(!mirror.get());

        settings.grid_size += 20;
        assert!(!mirror.update(&settings));
        assert!(!changes.has_changed().unwrap());

        settings.incognito = true;
        assert!(mirror.update(&settings));
        assert!(changes.has_changed().unwrap());
        assert!(mirror.read(|incognito| *incognito));
    }
}
