use std::marker::PhantomData;
use std::path::{Path, PathBuf};

use crate::core::files::{read_optional, remove_optional, write_atomic, write_private};
use crate::error::AppResult;

pub trait LineCodec {
    type Entry;
    type Ref<'a>;

    fn encode(entry: Self::Ref<'_>) -> String;

    fn decode(line: &str) -> Option<Self::Entry>;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Access {
    Shared,
    OwnerOnly,
}

pub struct LineFile<C> {
    file: PathBuf,
    access: Access,
    codec: PhantomData<fn() -> C>,
}

impl<C: LineCodec> LineFile<C> {
    pub fn new(file: PathBuf) -> Self {
        Self { file, access: Access::Shared, codec: PhantomData }
    }

    pub fn owner_only(file: PathBuf) -> Self {
        Self { file, access: Access::OwnerOnly, codec: PhantomData }
    }

    pub fn path(&self) -> &Path {
        &self.file
    }

    pub fn load<B: FromIterator<C::Entry>>(&self) -> AppResult<B> {
        let text = read_optional(&self.file)?.unwrap_or_default();
        Ok(text.lines().filter_map(C::decode).collect())
    }

    pub fn load_or_empty<B: FromIterator<C::Entry> + Default>(&self) -> B {
        self.load().unwrap_or_else(|err| {
            tracing::warn!("{} unreadable, starting empty: {err}", self.file.display());
            B::default()
        })
    }

    pub fn save<'a>(&self, entries: impl IntoIterator<Item = C::Ref<'a>>) -> AppResult<()> {
        self.write(&Self::encode(entries))
    }

    pub fn encode<'a>(entries: impl IntoIterator<Item = C::Ref<'a>>) -> String {
        entries.into_iter().map(C::encode).collect::<Vec<_>>().join("\n")
    }

    pub fn write(&self, text: &str) -> AppResult<()> {
        if text.is_empty() {
            return remove_optional(&self.file);
        }
        match self.access {
            Access::Shared => write_atomic(&self.file, text.as_bytes()),
            Access::OwnerOnly => write_private(&self.file, text.as_bytes()),
        }
    }
}

#[cfg(test)]
mod tests {
    use std::collections::BTreeMap;

    use super::*;
    use crate::core::files::TestDir;

    struct Pairs;

    impl LineCodec for Pairs {
        type Entry = (i64, i64);
        type Ref<'a> = (&'a i64, &'a i64);

        fn encode((a, b): Self::Ref<'_>) -> String {
            format!("{a} {b}")
        }

        fn decode(line: &str) -> Option<Self::Entry> {
            let (a, b) = line.split_once(' ')?;
            Some((a.parse().ok()?, b.parse().ok()?))
        }
    }

    #[test]
    fn a_missing_file_is_empty_and_an_empty_save_removes_it() {
        let dir = TestDir::new("line-file");
        let file = LineFile::<Pairs>::new(dir.join("pairs"));
        assert!(file.load::<BTreeMap<i64, i64>>().unwrap().is_empty());
        let pairs = BTreeMap::from([(1, 2), (3, 4)]);
        file.save(&pairs).unwrap();
        assert_eq!(std::fs::read_to_string(file.path()).unwrap(), "1 2\n3 4");
        assert_eq!(file.load::<BTreeMap<i64, i64>>().unwrap(), pairs);
        file.save(&BTreeMap::new()).unwrap();
        assert!(!file.path().exists());
        file.save(&BTreeMap::new()).unwrap();
    }

    #[test]
    fn broken_lines_are_skipped_and_other_errors_are_reported() {
        let dir = TestDir::new("line-file-broken");
        let file = LineFile::<Pairs>::new(dir.join("pairs"));
        std::fs::write(file.path(), "1 2\nnot a pair\n\n5 6\r\n").unwrap();
        assert_eq!(file.load::<Vec<_>>().unwrap(), vec![(1, 2), (5, 6)]);
        let folder = LineFile::<Pairs>::new(dir.to_path_buf());
        assert!(folder.load::<Vec<_>>().is_err());
        assert!(folder.load_or_empty::<Vec<_>>().is_empty());
    }

    #[cfg(unix)]
    #[test]
    fn an_owner_only_file_stays_private() {
        use std::os::unix::fs::PermissionsExt;
        let dir = TestDir::new("line-file-private");
        let file = LineFile::<Pairs>::owner_only(dir.join("pairs"));
        file.save(&BTreeMap::from([(1, 2)])).unwrap();
        assert_eq!(std::fs::metadata(file.path()).unwrap().permissions().mode() & 0o777, 0o600);
    }
}
