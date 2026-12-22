use std::path::Path;

#[cfg(unix)]
pub fn restrict_dir_to_owner(dir: &Path) {
    use std::os::unix::fs::PermissionsExt;
    let _ = std::fs::set_permissions(dir, std::fs::Permissions::from_mode(0o700));
}

#[cfg(not(unix))]
pub fn restrict_dir_to_owner(_dir: &Path) {}

#[cfg(all(target_os = "linux", target_env = "gnu"))]
pub fn tune_allocator() {
    unsafe {
        libc::mallopt(libc::M_MMAP_THRESHOLD, 256 * 1024);
    }
}

#[cfg(not(all(target_os = "linux", target_env = "gnu")))]
pub fn tune_allocator() {}


#[cfg(not(windows))]
pub fn system_language() -> Option<String> {
    ["LC_ALL", "LC_MESSAGES", "LANG"]
        .into_iter()
        .filter_map(|key| std::env::var(key).ok())
        .find(|value| !value.is_empty())
        .and_then(|value| posix_language(&value))
}

#[cfg(any(not(windows), test))]
fn posix_language(value: &str) -> Option<String> {
    let tag = value.split(['.', '@']).next().unwrap_or_default();
    (!tag.is_empty() && tag != "C" && tag != "POSIX").then(|| tag.replace('_', "-"))
}

#[cfg(windows)]
pub fn system_language() -> Option<String> {
    use windows_sys::Win32::Globalization::GetUserDefaultLocaleName;
    let mut buffer = [0u16; 85];
    let len = unsafe { GetUserDefaultLocaleName(buffer.as_mut_ptr(), buffer.len() as i32) };
    (len > 1).then(|| String::from_utf16_lossy(&buffer[..len as usize - 1]))
}

#[cfg(test)]
mod tests {
    use super::posix_language;

    #[test]
    fn posix_locale_names_become_language_tags() {
        assert_eq!(posix_language("pt_BR.UTF-8").as_deref(), Some("pt-BR"));
        assert_eq!(posix_language("de_DE@euro").as_deref(), Some("de-DE"));
        assert_eq!(posix_language("C.UTF-8"), None);
        assert_eq!(posix_language("POSIX"), None);
    }
}
