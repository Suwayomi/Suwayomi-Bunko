use std::path::PathBuf;

fn absolute_env(var: &str) -> Option<PathBuf> {
    std::env::var_os(var)
        .map(PathBuf::from)
        .filter(|p| p.is_absolute())
}

fn home_dir() -> Option<PathBuf> {
    absolute_env("HOME")
}

fn base(var: &str, home_rel: &str) -> Option<PathBuf> {
    absolute_env(var).or_else(|| home_dir().map(|h| h.join(home_rel)))
}

pub fn data_dir() -> Option<PathBuf> {
    base("XDG_DATA_HOME", ".local/share")
}

pub fn config_dir() -> Option<PathBuf> {
    base("XDG_CONFIG_HOME", ".config")
}

pub fn cache_dir() -> Option<PathBuf> {
    base("XDG_CACHE_HOME", ".cache")
}

pub fn state_dir() -> Option<PathBuf> {
    base("XDG_STATE_HOME", ".local/state")
}

fn user_dir(key: &str, default_name: &str) -> Option<PathBuf> {
    let home = home_dir()?;
    let from_file = config_dir()
        .and_then(|c| std::fs::read_to_string(c.join("user-dirs.dirs")).ok())
        .and_then(|text| parse_user_dir(&text, key, &home));
    Some(from_file.unwrap_or_else(|| home.join(default_name)))
}

fn parse_user_dir(text: &str, key: &str, home: &std::path::Path) -> Option<PathBuf> {
    let prefix = format!("XDG_{key}_DIR=");
    let value = text
        .lines()
        .find_map(|l| l.trim().strip_prefix(prefix.as_str()))?
        .trim()
        .trim_matches('"');
    let path = match value.strip_prefix("$HOME") {
        Some(rest) => home.join(rest.trim_start_matches('/')),
        None => PathBuf::from(value),
    };
    (path.is_absolute() && path != home).then_some(path)
}

pub fn picture_dir() -> Option<PathBuf> {
    user_dir("PICTURES", "Pictures")
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::Path;

    #[test]
    fn user_dirs_expand_home() {
        let home = Path::new("/home/u");
        let text = "# c\nXDG_PICTURES_DIR=\"$HOME/Bilder\"\nXDG_DESKTOP_DIR=\"/data/desk\"\n";
        assert_eq!(
            parse_user_dir(text, "PICTURES", home),
            Some("/home/u/Bilder".into())
        );
        assert_eq!(
            parse_user_dir(text, "DESKTOP", home),
            Some("/data/desk".into())
        );
        assert_eq!(parse_user_dir(text, "MUSIC", home), None);
        assert_eq!(
            parse_user_dir("XDG_PICTURES_DIR=\"$HOME/\"", "PICTURES", home),
            None
        );
    }
}
