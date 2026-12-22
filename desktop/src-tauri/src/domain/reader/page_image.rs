const NAME_BYTES: usize = 255;
pub const FREE_NAME_TRIES: u32 = 999;
const FREE_NAME_ROOM: usize = " (999)".len();
const FOLDER_CHARS: usize = 100;
const FILE_CHARS: usize = 200;
const RESERVED: [&str; 22] = [
    "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2",
    "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
];

fn path_safe(text: &str) -> String {
    text.chars().filter(|c| !matches!(c, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|') && !c.is_control()).collect::<String>().trim().to_owned()
}

fn take(text: &str, chars: usize, bytes: usize) -> &str {
    let mut end = 0;
    for (i, (at, c)) in text.char_indices().enumerate() {
        if i == chars || at + c.len_utf8() > bytes {
            break;
        }
        end = at + c.len_utf8();
    }
    &text[..end]
}

fn not_reserved(name: &str) -> String {
    let base = name.split('.').next().unwrap_or(name).trim_end();
    if RESERVED.iter().any(|reserved| reserved.eq_ignore_ascii_case(base)) {
        format!("{base}_{}", &name[base.len()..])
    } else {
        name.to_owned()
    }
}

pub fn folder_name(manga: &str) -> String {
    let safe = path_safe(manga);
    let name = take(&safe, FOLDER_CHARS, NAME_BYTES).trim_matches(|c| c == '.' || c == ' ');
    if name.is_empty() {
        "Unknown".to_owned()
    } else {
        not_reserved(name)
    }
}

pub fn page_file_name(manga: &str, chapter: &str, page: i32, extension: &str) -> String {
    let safe = path_safe(&format!("{manga} - {chapter} - {page:03}"));
    let budget = NAME_BYTES - FREE_NAME_ROOM - 1 - extension.len();
    not_reserved(&format!("{}.{extension}", take(&safe, FILE_CHARS, budget)))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn names_match_the_android_client() {
        assert_eq!(folder_name("What?/If: "), "WhatIf");
        assert_eq!(folder_name("..."), "Unknown");
        assert_eq!(page_file_name("A/B", "Ch. 1", 7, "png"), "AB - Ch. 1 - 007.png");
    }

    #[test]
    fn names_fit_the_byte_limit_at_a_char_boundary() {
        let title = "漫".repeat(200);
        let folder = folder_name(&title);
        assert!(folder.len() <= NAME_BYTES);
        assert_eq!(folder, "漫".repeat(NAME_BYTES / 3));
        let file = page_file_name(&title, "第一話", 12, "webp");
        assert!(file.len() + FREE_NAME_ROOM <= NAME_BYTES);
        assert!(file.ends_with("漫.webp"));
        assert_eq!(folder_name(&"a".repeat(300)), "a".repeat(FOLDER_CHARS));
        assert_eq!(page_file_name(&"a".repeat(300), "1", 1, "png"), format!("{}.png", "a".repeat(FILE_CHARS)));
        assert_eq!(take("aé", 5, 2), "a");
    }

    #[test]
    fn windows_reserved_names_get_a_suffix() {
        assert_eq!(folder_name("con"), "con_");
        assert_eq!(folder_name("NUL.d"), "NUL_.d");
        assert_eq!(folder_name("Lpt9 "), "Lpt9_");
        assert_eq!(folder_name("COM10"), "COM10");
        assert_eq!(folder_name("Console"), "Console");
        assert_eq!(page_file_name("CON", "1", 1, "png"), "CON - 1 - 001.png");
    }
}
