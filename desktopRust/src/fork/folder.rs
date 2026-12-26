/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Where the app keeps its data. The server finds the same place by the same rule (PortableFolder.kt).

use std::{
    env,
    ffi::OsString,
    path::{Path, PathBuf},
};

/// Set by the launcher: the portable app's own folder.
pub const PORTABLE: &str = "SIMPMUSIC_PORTABLE";

/// The portable app's folder. None in an installed app and in development.
pub fn portable() -> Option<PathBuf> {
    env::var_os(PORTABLE)
        .filter(|root| !root.is_empty())
        .map(PathBuf::from)
}

/// The home the app and its server keep their files under, which is never the person's own.
pub fn home() -> Option<PathBuf> {
    home_for(env::var_os(PORTABLE), env::home_dir().as_deref())
}

fn home_for(portable: Option<OsString>, person: Option<&Path>) -> Option<PathBuf> {
    match portable.filter(|root| !root.is_empty()) {
        Some(root) => Some(PathBuf::from(root).join("data")),
        None => Some(person?.join(".dumusic")),
    }
}

/// Where what makes a start quick is kept, all of which can be made again. Not in the system's folder for temporary
/// files: a portable app takes it along. In a folder of its own, which the launcher leaves out of its copy of the data.
pub fn quick_start() -> Option<PathBuf> {
    Some(home()?.join(".simpmusic").join("quick-start"))
}

/// The launcher that has to start the portable app's window, when the window was started without it: only the launcher
/// says where the data is, and puts updates in place.
pub fn skipped_launcher() -> Option<PathBuf> {
    launcher_above(portable(), &env::current_exe().ok()?)
}

fn launcher_above(portable: Option<PathBuf>, exe: &Path) -> Option<PathBuf> {
    let app = exe.parent()?;
    let launcher = app.parent()?.join("DUMusic.exe");
    let skipped = portable.is_none() && app.join("build.txt").is_file() && launcher.is_file();
    skipped.then_some(launcher)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    #[test]
    fn the_data_is_in_the_portable_folder_or_in_our_own_one() {
        let person = Path::new("/home/ada");
        assert_eq!(
            home_for(Some("/usb/DUMusic".into()), Some(person)),
            Some(Path::new("/usb/DUMusic").join("data"))
        );
        for unset in [None, Some(OsString::new())] {
            assert_eq!(home_for(unset, Some(person)), Some(person.join(".dumusic")));
        }
        assert_eq!(home_for(None, None), None);
    }

    #[test]
    fn only_a_portable_window_without_its_launcher_goes_back_to_it() {
        let root = env::temp_dir().join(format!("dumusic-launcher-{}", std::process::id()));
        let (app, launcher) = (root.join("app"), root.join("DUMusic.exe"));
        let window = app.join("DUMusic.exe");
        fs::create_dir_all(&app).unwrap();
        fs::write(&launcher, "").unwrap();
        // Any other folder with a program of this name above it.
        assert_eq!(launcher_above(None, &window), None);
        fs::write(app.join("build.txt"), "1").unwrap();
        assert_eq!(launcher_above(None, &window), Some(launcher));
        assert_eq!(launcher_above(Some(root.clone()), &window), None);
        fs::remove_dir_all(root).unwrap();
    }
}
