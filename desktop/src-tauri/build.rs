use std::collections::{BTreeMap, BTreeSet};
use std::{env, fs, path::PathBuf};

fn manifest_dir() -> PathBuf {
    PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap())
}

fn out_dir() -> PathBuf {
    PathBuf::from(env::var("OUT_DIR").unwrap())
}

fn bundle_locales() {
    let dir = manifest_dir().join("locales");
    println!("cargo:rerun-if-changed={}", dir.display());
    let mut entries: Vec<(String, PathBuf)> = fs::read_dir(&dir)
        .map(|rd| {
            rd.flatten()
                .map(|e| e.path())
                .filter(|p| p.extension().is_some_and(|x| x == "json"))
                .filter_map(|p| Some((p.file_stem()?.to_str()?.to_owned(), p)))
                .collect()
        })
        .unwrap_or_default();
    entries.sort();
    let mut out = String::from("&[\n");
    for (code, path) in entries {
        out.push_str(&format!(
            "    ({code:?}, include_str!({:?})),\n",
            path.display().to_string()
        ));
    }
    out.push_str("]\n");
    fs::write(out_dir().join("bundled_locales.rs"), out).unwrap();
}

fn mask(text: &str) -> String {
    let bytes = text.as_bytes();
    let mut out = bytes.to_vec();
    let mut i = 0;
    while i < bytes.len() {
        let rest = &bytes[i..];
        let end = if rest[0] == b'#' {
            rest.iter().position(|&c| c == b'\n' || c == b'\r').map_or(bytes.len(), |n| i + n)
        } else if rest.starts_with(b"\"\"\"") {
            let mut j = i + 3;
            while j < bytes.len() && !bytes[j..].starts_with(b"\"\"\"") {
                j += if bytes[j..].starts_with(b"\\\"\"\"") { 4 } else { 1 };
            }
            (j + 3).min(bytes.len())
        } else if rest[0] == b'"' {
            let mut j = i + 1;
            while j < bytes.len() && bytes[j] != b'"' && bytes[j] != b'\n' {
                j += if bytes[j] == b'\\' { 2 } else { 1 };
            }
            (j + 1).min(bytes.len())
        } else {
            i += 1;
            continue;
        };
        out[i..end].fill(b' ');
        i = end;
    }
    String::from_utf8(out).unwrap()
}

fn definitions(text: &str) -> Vec<String> {
    let masked = mask(text);
    let mut out = Vec::new();
    let (mut depth, mut start) = (0usize, None);
    for (i, c) in masked.char_indices() {
        if start.is_none() && !c.is_whitespace() && c != ',' {
            start = Some(i);
        }
        match c {
            '{' => depth += 1,
            '}' => {
                depth = depth.checked_sub(1).unwrap_or_else(|| panic!("unbalanced `}}` at byte {i}"));
                if depth == 0 {
                    out.push(text[start.take().unwrap()..=i].to_owned());
                }
            }
            _ => {}
        }
    }
    out
}

fn head_name(def: &str) -> Option<(String, String)> {
    let masked = mask(def);
    let mut words = masked.split(|c: char| c.is_whitespace() || c == '(' || c == '{').filter(|w| !w.is_empty());
    Some((words.next()?.to_owned(), words.next()?.to_owned()))
}

fn spreads(def: &str) -> Vec<String> {
    mask(def)
        .split("...")
        .skip(1)
        .filter_map(|rest| {
            let name: String = rest.chars().take_while(|c| c.is_alphanumeric() || *c == '_').collect();
            (!name.is_empty() && name != "on").then_some(name)
        })
        .collect()
}

fn add_typename(text: &str) -> String {
    let masked = mask(text);
    let mut stack: Vec<(usize, bool)> = Vec::new();
    let mut inserts = Vec::new();
    for (i, b) in masked.bytes().enumerate() {
        match b {
            b'{' => stack.push((i + 1, false)),
            b'}' => {
                if let Some((at, true)) = stack.pop() {
                    inserts.push(at);
                }
            }
            b'.' if masked[i..].starts_with("... on ") => {
                if let Some(top) = stack.last_mut() {
                    top.1 = true;
                }
            }
            _ => {}
        }
    }
    inserts.sort_unstable();
    let mut out = String::with_capacity(text.len() + inserts.len() * 12);
    let mut last = 0;
    for at in inserts {
        out.push_str(&text[last..at]);
        out.push_str(" __typename");
        last = at;
    }
    out.push_str(&text[last..]);
    out
}

fn drop_null_defaults(def: &str) -> String {
    let Some(end) = mask(def).find('{') else { return def.to_owned() };
    def[..end].replace(" = null", "") + &def[end..]
}

fn split_graphql() {
    let root = manifest_dir().join("graphql");
    println!("cargo:rerun-if-changed={}", root.display());
    let files = |dir: &PathBuf| -> Vec<PathBuf> {
        let mut files: Vec<PathBuf> = fs::read_dir(dir)
            .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|x| x == "graphql")).collect())
            .unwrap_or_default();
        files.sort();
        files
    };
    let mut fragments = BTreeMap::new();
    for path in files(&root.join("fragments")).into_iter().chain(files(&root)) {
        for def in definitions(&fs::read_to_string(&path).unwrap()) {
            if let Some((kind, name)) = head_name(&def) {
                if kind == "fragment" {
                    fragments.insert(name, def);
                }
            }
        }
    }
    let out = root.join(".combined");
    fs::create_dir_all(&out).unwrap();
    let mut written = BTreeSet::new();
    for path in files(&root) {
        for def in definitions(&fs::read_to_string(&path).unwrap()) {
            let Some((kind, name)) = head_name(&def) else { continue };
            if !matches!(kind.as_str(), "query" | "mutation" | "subscription") {
                continue;
            }
            let mut needed = BTreeSet::new();
            let mut queue = spreads(&def);
            while let Some(next) = queue.pop() {
                if needed.insert(next.clone()) {
                    queue.extend(spreads(fragments.get(&next).unwrap_or_else(|| panic!("{name} uses unknown fragment {next}"))));
                }
            }
            let mut text = add_typename(&drop_null_defaults(&def));
            for frag in &needed {
                text.push_str("\n\n");
                text.push_str(&fragments[frag]);
            }
            text.push('\n');
            let dest = out.join(format!("{name}.graphql"));
            if fs::read_to_string(&dest).ok().as_deref() != Some(text.as_str()) {
                fs::write(dest, text).unwrap();
            }
            assert!(written.insert(name.clone()), "two operations are named {name}");
        }
    }
    for stale in files(&out) {
        if !stale.file_stem().and_then(|s| s.to_str()).is_some_and(|s| written.contains(s)) {
            fs::remove_file(stale).unwrap();
        }
    }
    let mut arms = String::from("macro_rules! with_operation_file {\n");
    for name in &written {
        arms.push_str(&format!("    ($then:ident, {name}) => {{ $then!({name}, \"graphql/.combined/{name}.graphql\"); }};\n"));
    }
    arms.push_str(
        "    ($then:ident, $other:ident) => { compile_error!(concat!(\"no operation named \", stringify!($other), \" in src-tauri/graphql/\")); };\n}\n",
    );
    fs::write(out_dir().join("operations.rs"), arms).unwrap();
}

fn main() {
    bundle_locales();
    split_graphql();
    tauri_build::build();
}
