use std::fs::OpenOptions;
use std::io::ErrorKind;
use std::path::{Path, PathBuf};

use super::page_image::FREE_NAME_TRIES;
use crate::error::{AppError, AppResult};

const APP_FOLDER: &str = "Suwayomi-Bunko";

pub struct PageImageStore {
    pictures: Option<PathBuf>,
}

impl PageImageStore {
    pub fn new(pictures: Option<PathBuf>) -> Self {
        Self { pictures }
    }

    fn default_root(&self) -> Option<PathBuf> {
        self.pictures.as_ref().map(|pictures| pictures.join(APP_FOLDER))
    }

    pub fn root(&self, tree: &str) -> AppResult<PathBuf> {
        if tree.is_empty() {
            return self.default_root().ok_or_else(|| AppError::Platform("No pictures folder was found".to_owned()));
        }
        let picked = PathBuf::from(tree);
        if !picked.is_absolute() {
            return Err(AppError::Validation("The image save folder must be a full path".to_owned()));
        }
        Ok(if picked.file_name().is_some_and(|name| name == APP_FOLDER) { picked } else { picked.join(APP_FOLDER) })
    }

    pub async fn save(&self, tree: &str, folder: &str, name: &str, bytes: Vec<u8>) -> AppResult<PathBuf> {
        let dir = self.root(tree)?.join(folder);
        let name = name.to_owned();
        crate::core::blocking::blocking_result(move || -> AppResult<PathBuf> {
            std::fs::create_dir_all(&dir)?;
            let file = claim_free_name(&dir, &name)?;
            if let Err(e) = crate::core::files::write_atomic(&file, &bytes) {
                let _ = std::fs::remove_file(&file);
                return Err(e);
            }
            Ok(file)
        })
        .await
    }
}

fn claim_free_name(dir: &Path, name: &str) -> AppResult<PathBuf> {
    let (stem, ext) = name.rsplit_once('.').unwrap_or((name, ""));
    for n in 0..=FREE_NAME_TRIES {
        let candidate = match n {
            0 => name.to_owned(),
            _ if ext.is_empty() => format!("{stem} ({n})"),
            _ => format!("{stem} ({n}).{ext}"),
        };
        let path = dir.join(candidate);
        match OpenOptions::new().write(true).create_new(true).open(&path) {
            Ok(_) => return Ok(path),
            Err(e) if e.kind() == ErrorKind::AlreadyExists => {}
            Err(e) => return Err(e.into()),
        }
    }
    Err(AppError::Platform(format!("No free name for {name}")))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_picked_folder_gets_the_app_folder_unless_it_is_one() {
        let base = std::env::temp_dir();
        let pictures = base.join("Pictures");
        let art = base.join("art");
        let store = PageImageStore::new(Some(pictures.clone()));
        assert_eq!(store.root("").unwrap(), pictures.join(APP_FOLDER));
        assert_eq!(store.root(art.to_str().unwrap()).unwrap(), art.join(APP_FOLDER));
        let own = art.join(APP_FOLDER);
        assert_eq!(store.root(own.to_str().unwrap()).unwrap(), own);
        assert!(store.root("relative").is_err());
        assert!(PageImageStore::new(None).root("").is_err());
    }

    #[test]
    fn a_taken_name_gets_a_number_and_the_tries_end() {
        let dir = std::env::temp_dir().join(format!("bunko-free-name-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        assert_eq!(claim_free_name(&dir, "a.png").unwrap(), dir.join("a.png"));
        assert_eq!(claim_free_name(&dir, "a.png").unwrap(), dir.join("a (1).png"));
        assert_eq!(claim_free_name(&dir, "b").unwrap(), dir.join("b"));
        assert_eq!(claim_free_name(&dir, "b").unwrap(), dir.join("b (1)"));
        for n in 2..=FREE_NAME_TRIES {
            std::fs::write(dir.join(format!("a ({n}).png")), b"").unwrap();
        }
        assert!(claim_free_name(&dir, "a.png").is_err());
        std::fs::remove_dir_all(&dir).unwrap();
    }
}
