/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The covers of the user's own music: `own:cover:<source>:<item>?w544-h544`, which only the server can get.

/// Lists and the player share pictures of one of these sizes instead of each having its own.
const SIZES: [u32; 4] = [160, 320, 640, 1200];

pub fn is_own(url: &str) -> bool {
    url.starts_with("own:cover:")
}

/// Whether there can be a picture at `url`. A song of one's own without a cover has its own name there.
pub fn loads(url: &str) -> bool {
    is_own(url)
        || ["https://", "http://", "file:"]
            .iter()
            .any(|scheme| url.starts_with(scheme))
}

/// The address of the same cover, at least `side` pixels large.
pub fn sized(url: &str, side: u32) -> String {
    let size = SIZES.into_iter().find(|size| *size >= side);
    let size = size.unwrap_or(SIZES[SIZES.len() - 1]);
    let cover = url.split('?').next().unwrap_or(url);
    format!("{cover}?w{size}-h{size}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_own_cover_comes_in_one_of_a_few_sizes() {
        let url = "own:cover:device:a%3Fb?w544-h544";
        assert_eq!(sized(url, 96), "own:cover:device:a%3Fb?w160-h160");
        assert_eq!(sized(url, 321), "own:cover:device:a%3Fb?w640-h640");
        assert_eq!(sized(url, 4000), "own:cover:device:a%3Fb?w1200-h1200");
    }

    #[test]
    fn a_song_without_a_cover_has_nothing_to_load() {
        assert!(loads("own:cover:device:a?w544-h544"));
        assert!(!loads("own:song:device:a?w544-h544"));
    }
}
