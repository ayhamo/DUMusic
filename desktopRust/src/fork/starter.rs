/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! How the launcher hears that a new version does not work, and takes it back. The one of 2.10.0 does so through a Java
//! program that opens the window for it (WindowStarter.kt).

use crate::{api::ServerExit, server::Server, ui::session::Session};
use gpui_kit::App;
use std::{env, io, sync::Arc, thread};

/// Ends the app with that program, which ends without a word when the launcher takes an update back. The launcher puts
/// the data back as well and has five seconds to move the files, so nothing is saved.
pub fn follow(server: Arc<Server>) {
    if env::var_os("DUMUSIC_STARTER").is_none() {
        return;
    }
    thread::spawn(move || {
        let _ = io::copy(&mut io::stdin(), &mut io::sink());
        server.kill();
        std::process::exit(1);
    });
}

/// Whether the app ends because its window did not open or its server did not start or stay.
pub(crate) fn has_failed(cx: &App) -> bool {
    match cx.try_global::<Session>() {
        Some(session) => session
            .stopped
            .is_some_and(|why| !matches!(why, ServerExit::Duplicate)),
        None => true,
    }
}
