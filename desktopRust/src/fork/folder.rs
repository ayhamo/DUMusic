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

#[cfg(test)]
mod tests {
    use super::*;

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
}
