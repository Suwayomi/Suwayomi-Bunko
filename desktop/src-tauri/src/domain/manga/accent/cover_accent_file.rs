use crate::core::line_file::{LineCodec, LineFile};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CachedAccent {
    pub cover_hash: i32,
    pub argb: Option<u32>,
}

pub struct AccentLines;

impl LineCodec for AccentLines {
    type Entry = (i64, CachedAccent);
    type Ref<'a> = (&'a i64, &'a CachedAccent);

    fn encode((id, accent): Self::Ref<'_>) -> String {
        match accent.argb {
            Some(argb) => format!("{id} {} {argb:x}", accent.cover_hash),
            None => format!("{id} {} -", accent.cover_hash),
        }
    }

    fn decode(line: &str) -> Option<Self::Entry> {
        let parts: Vec<&str> = line.split(' ').collect();
        let [id, hash, argb] = parts.as_slice() else {
            return None;
        };
        let id = id.parse::<i64>().ok()?;
        let cover_hash = hash.parse::<i32>().ok()?;
        let argb = if *argb == "-" { None } else { Some(u32::from_str_radix(argb, 16).ok()?) };
        Some((id, CachedAccent { cover_hash, argb }))
    }
}

pub type CoverAccentFile = LineFile<AccentLines>;

#[cfg(test)]
mod tests {
    use std::collections::BTreeMap;

    use super::*;
    use crate::core::files::TestDir;

    #[test]
    fn lines_follow_the_android_format() {
        let dir = TestDir::new("cover-accent-lines");
        let file = CoverAccentFile::new(dir.join("cover_accents"));
        let accents = BTreeMap::from([
            (3, CachedAccent { cover_hash: -1_234_567, argb: Some(0xff81_7617) }),
            (11, CachedAccent { cover_hash: 42, argb: None }),
        ]);
        file.save(&accents).unwrap();
        assert_eq!(std::fs::read_to_string(file.path()).unwrap(), "3 -1234567 ff817617\n11 42 -");
        assert_eq!(file.load::<BTreeMap<_, _>>().unwrap(), accents);
    }

    #[test]
    fn broken_lines_are_skipped() {
        let text = "1 2 ff000000\n\nx 2 -\n2 x -\n3 4 zz\n4 5\n5 6 - extra\n6 7 -\r\n";
        let decoded: BTreeMap<i64, CachedAccent> = text.lines().filter_map(AccentLines::decode).collect();
        assert_eq!(decoded.keys().copied().collect::<Vec<_>>(), vec![1, 6]);
        assert_eq!(decoded[&6], CachedAccent { cover_hash: 7, argb: None });
    }
}
