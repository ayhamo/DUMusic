/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What DUMusic adds to the window that is neither a page nor a component.

pub mod awake;
pub mod cover;
pub mod folder;
pub mod logins;
pub mod starter;

/// Whether SimpMusic's requests for a review or a star, its blog, its banners and its releases are shown.
pub const SIMPMUSIC_MESSAGES: bool = false;

/// What the app is called where SimpMusic writes its own name into the code.
pub const NAME: &str = "DUMusic";
/// Where our releases and our issues are.
pub const REPOSITORY: &str = "https://github.com/ayhamo/DUMusic";
