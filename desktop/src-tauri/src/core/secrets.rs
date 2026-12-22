use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, OnceLock, PoisonError};

use keyring::Entry;

use crate::core::blocking::blocking_result;
use crate::core::files::{remove_optional, write_private};
use crate::error::{AppError, AppResult};
use crate::state::KEYRING_SERVICE;

crate::core::text_enum! {
    #[derive(PartialOrd, Ord)]
    pub enum SecretKey {
        AuthPassword = "auth_password",
        UiAccessToken = "ui_access_token",
        UiRefreshToken = "ui_refresh_token",
        SimpleSession = "simple_session",
        SimpleUsername = "simple_username",
        SimplePassword = "simple_password",
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, serde::Serialize, specta::Type)]
#[serde(rename_all = "snake_case")]
pub enum SecretBackend {
    Keyring,
    PrivateFile,
}

pub struct SecretStore {
    file: PathBuf,
    on_file: AtomicBool,
    lock: Mutex<()>,
}

impl SecretStore {
    pub fn new(config_dir: &Path) -> Self {
        Self {
            file: config_dir.join("secrets.json"),
            on_file: AtomicBool::new(false),
            lock: Mutex::new(()),
        }
    }

    pub fn backend(&self) -> SecretBackend {
        if self.on_file.load(Ordering::Relaxed) {
            SecretBackend::PrivateFile
        } else {
            SecretBackend::Keyring
        }
    }

    pub fn get_all(&self) -> BTreeMap<SecretKey, String> {
        let mut file = self.read_file();
        let mut restored = Vec::new();
        let values = SecretKey::ALL
            .into_iter()
            .map(|key| {
                let value = match file.remove(key.as_str()) {
                    Some(value) => {
                        if self.restore_keyring(key, &value) {
                            restored.push(key);
                        }
                        value
                    }
                    None => self.keyring_value(key).unwrap_or_default(),
                };
                (key, value)
            })
            .collect();
        if !restored.is_empty() {
            let cleared = self.edit_file(|f| {
                let before = f.len();
                f.retain(|key, _| !restored.iter().any(|moved| moved.as_str() == key));
                f.len() != before
            });
            if let Err(err) = cleared {
                tracing::warn!("Could not clear the secrets moved back into the keyring: {err}");
            }
        }
        values
    }

    fn restore_keyring(&self, key: SecretKey, value: &str) -> bool {
        if self.backend() != SecretBackend::Keyring {
            return false;
        }
        let restored = entry(key).and_then(|e| if value.is_empty() { e.delete_credential() } else { e.set_password(value) });
        match restored {
            Ok(()) | Err(keyring::Error::NoEntry) => true,
            Err(err) => {
                self.fall_back(&err);
                false
            }
        }
    }

    fn keyring_value(&self, key: SecretKey) -> Option<String> {
        if self.backend() != SecretBackend::Keyring {
            return None;
        }
        match entry(key).and_then(|e| e.get_password()) {
            Ok(secret) if !secret.is_empty() => Some(secret),
            Ok(_) | Err(keyring::Error::NoEntry) => None,
            Err(err) => {
                self.fall_back(&err);
                None
            }
        }
    }

    pub fn set(&self, key: SecretKey, value: &str) -> AppResult<()> {
        if value.is_empty() {
            return self.delete(key);
        }
        if value.contains(['\0', '\n', '\r']) {
            return Err(AppError::Validation("A secret can't contain line breaks".to_owned()));
        }
        if self.backend() == SecretBackend::Keyring {
            match entry(key).and_then(|e| e.set_password(value)) {
                Ok(()) => return self.edit_file(|f| f.remove(key.as_str()).is_some()),
                Err(err) => self.fall_back(&err),
            }
        }
        self.edit_file(|f| f.insert(key.as_str().to_owned(), value.to_owned()).as_deref() != Some(value))
    }

    pub fn delete(&self, key: SecretKey) -> AppResult<()> {
        if self.backend() == SecretBackend::Keyring {
            match entry(key).and_then(|e| e.delete_credential()) {
                Ok(()) | Err(keyring::Error::NoEntry) => return self.edit_file(|f| f.remove(key.as_str()).is_some()),
                Err(err) => self.fall_back(&err),
            }
        }
        self.edit_file(|f| f.insert(key.as_str().to_owned(), String::new()).as_deref() != Some(""))
    }

    fn fall_back(&self, err: &keyring::Error) {
        if !self.on_file.swap(true, Ordering::Relaxed) {
            tracing::warn!("No usable keyring ({err}); keeping secrets in an owner-only file");
        }
    }

    fn read_file(&self) -> BTreeMap<String, String> {
        std::fs::read(&self.file)
            .ok()
            .and_then(|raw| serde_json::from_slice(&raw).ok())
            .unwrap_or_default()
    }

    fn edit_file(&self, change: impl FnOnce(&mut BTreeMap<String, String>) -> bool) -> AppResult<()> {
        let _guard = self.lock.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        let mut secrets = self.read_file();
        if !change(&mut secrets) {
            return Ok(());
        }
        if secrets.is_empty() {
            return remove_optional(&self.file);
        }
        write_private(&self.file, &serde_json::to_vec(&secrets)?)
    }
}

fn entry(key: SecretKey) -> keyring::Result<Entry> {
    Entry::new(KEYRING_SERVICE, key.as_str())
}

pub struct SecretPreferences {
    store: Arc<SecretStore>,
    values: OnceLock<Mutex<BTreeMap<SecretKey, String>>>,
}

struct Unblock<'a>(&'a OnceLock<Mutex<BTreeMap<SecretKey, String>>>);

impl Drop for Unblock<'_> {
    fn drop(&mut self) {
        let _ = self.0.set(Mutex::new(BTreeMap::new()));
    }
}

pub struct Preference<'a> {
    preferences: &'a SecretPreferences,
    key: SecretKey,
}

impl SecretPreferences {
    pub fn load(store: Arc<SecretStore>) -> Arc<Self> {
        let preferences = Arc::new(Self { store, values: OnceLock::new() });
        let loader = Arc::clone(&preferences);
        if let Err(err) = std::thread::Builder::new().name("secrets".to_owned()).spawn(move || loader.fill()) {
            tracing::warn!("Could not start the secrets loader, loading here: {err}");
            preferences.fill();
        }
        preferences
    }

    fn fill(&self) {
        let _unblock = Unblock(&self.values);
        let _ = self.values.set(Mutex::new(self.store.get_all()));
    }

    fn values(&self) -> std::sync::MutexGuard<'_, BTreeMap<SecretKey, String>> {
        self.values.wait().lock().unwrap_or_else(PoisonError::into_inner)
    }

    pub fn preference(&self, key: SecretKey) -> Preference<'_> {
        Preference { preferences: self, key }
    }
}

impl Preference<'_> {
    pub fn get(&self) -> String {
        self.preferences.values().get(&self.key).cloned().unwrap_or_default()
    }

    pub fn is_set(&self) -> bool {
        !self.get().is_empty()
    }

    pub async fn set(&self, value: &str) -> AppResult<()> {
        if self.get() == value {
            return Ok(());
        }
        let store = Arc::clone(&self.preferences.store);
        let (key, stored) = (self.key, value.to_owned());
        blocking_result(move || store.set(key, &stored)).await?;
        self.preferences.values().insert(self.key, value.to_owned());
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn on_file(dir: &Path) -> SecretStore {
        let store = SecretStore::new(dir);
        store.on_file.store(true, Ordering::Relaxed);
        store
    }

    #[test]
    fn the_file_remembers_a_change_and_a_removal_made_without_the_keyring() {
        let dir = crate::core::files::TestDir::new("secrets");
        let store = on_file(&dir);
        store.set(SecretKey::AuthPassword, "new").unwrap();
        store.set(SecretKey::UiAccessToken, "token").unwrap();
        store.delete(SecretKey::UiAccessToken).unwrap();
        store.set(SecretKey::SimpleSession, "").unwrap();

        let file = store.read_file();
        assert_eq!(file.get("auth_password").map(String::as_str), Some("new"));
        assert_eq!(file.get("ui_access_token").map(String::as_str), Some(""));
        assert_eq!(file.get("simple_session").map(String::as_str), Some(""));

        let values = on_file(&dir).get_all();
        assert_eq!(values.len(), SecretKey::ALL.len());
        assert_eq!(values[&SecretKey::AuthPassword], "new");
        assert_eq!(values[&SecretKey::UiAccessToken], "");
        assert_eq!(values[&SecretKey::UiRefreshToken], "");

        store.set(SecretKey::UiAccessToken, "again").unwrap();
        assert_eq!(on_file(&dir).get_all()[&SecretKey::UiAccessToken], "again");
        assert_eq!(on_file(&dir).read_file().len(), 3);
    }
}
