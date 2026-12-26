/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Pages to log in on, which come back to the app over a link of its own.

const PAGES: [(&str, &str); 3] = [
    ("https://www.last.fm/api/auth", "wordbyword"),
    ("https://discord.com/oauth2/authorize", "simpmusic"),
    ("https://libre.fm/api/auth", "simpmusic"),
];

/// The scheme a login on this page comes back on. None for any other page.
pub fn scheme_of(page: &str) -> Option<&'static str> {
    let of = PAGES.iter().find(|(login, _)| {
        page.strip_prefix(login)
            .is_some_and(|rest| rest.is_empty() || rest.starts_with(['?', '/']))
    });
    of.map(|&(_, scheme)| scheme)
}

#[cfg(test)]
mod tests {
    use super::scheme_of;

    #[test]
    fn only_a_login_takes_its_links_over() {
        let scheme = |page| scheme_of(page);
        assert_eq!(
            scheme("https://www.last.fm/api/auth/?api_key=a&cb=b"),
            Some("wordbyword")
        );
        assert_eq!(
            scheme("https://discord.com/oauth2/authorize?client_id=1"),
            Some("simpmusic")
        );
        assert_eq!(
            scheme("https://libre.fm/api/auth/?api_key=a"),
            Some("simpmusic")
        );
        assert_eq!(scheme("https://www.last.fm/user/ada"), None);
        assert_eq!(scheme("https://libre.fm/api/authors"), None);
    }
}
