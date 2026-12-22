use std::path::PathBuf;

pub struct Bases {
    pub data: PathBuf,
    pub config: PathBuf,
    pub cache: PathBuf,
    pub state: PathBuf,
}

#[cfg(unix)]
pub fn bases() -> Option<Bases> {
    use super::xdg;
    Some(Bases {
        data: xdg::data_dir()?,
        config: xdg::config_dir()?,
        cache: xdg::cache_dir()?,
        state: xdg::state_dir()?,
    })
}

#[cfg(windows)]
pub fn bases() -> Option<Bases> {
    use windows_sys::Win32::UI::Shell::{FOLDERID_LocalAppData, FOLDERID_RoamingAppData};
    let roaming = known_folder(&FOLDERID_RoamingAppData).or_else(|| env_folder("APPDATA"))?;
    let local = known_folder(&FOLDERID_LocalAppData)
        .or_else(|| env_folder("LOCALAPPDATA"))
        .unwrap_or_else(|| roaming.clone());
    Some(Bases {
        data: roaming.clone(),
        config: roaming,
        cache: local.clone(),
        state: local,
    })
}

#[cfg(unix)]
pub fn pictures() -> Option<PathBuf> {
    super::xdg::picture_dir()
}

#[cfg(windows)]
pub fn pictures() -> Option<PathBuf> {
    known_folder(&windows_sys::Win32::UI::Shell::FOLDERID_Pictures)
        .or_else(|| env_folder("USERPROFILE").map(|home| home.join("Pictures")))
}

#[cfg(windows)]
fn env_folder(var: &str) -> Option<PathBuf> {
    std::env::var_os(var).map(PathBuf::from).filter(|p| p.is_absolute())
}

#[cfg(windows)]
fn known_folder(id: &windows_sys::core::GUID) -> Option<PathBuf> {
    use std::os::windows::ffi::OsStringExt;
    use windows_sys::Win32::System::Com::CoTaskMemFree;
    use windows_sys::Win32::UI::Shell::{SHGetKnownFolderPath, KF_FLAG_DEFAULT};

    let mut raw: windows_sys::core::PWSTR = std::ptr::null_mut();
    let status = unsafe { SHGetKnownFolderPath(id, KF_FLAG_DEFAULT as u32, std::ptr::null_mut(), &mut raw) };
    let path = (status >= 0 && !raw.is_null()).then(|| {
        let len = (0..).take_while(|&i| unsafe { *raw.add(i) } != 0).count();
        PathBuf::from(std::ffi::OsString::from_wide(unsafe { std::slice::from_raw_parts(raw, len) }))
    });
    unsafe { CoTaskMemFree(raw as *const _) };
    path.filter(|p| p.is_absolute())
}
