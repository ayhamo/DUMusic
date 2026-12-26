/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The Java program that opens the window for the launcher of 2.10.0 (WindowStarter.kt).

use crate::{api::Inbox, platform};
use gpui_kit::App;
use std::{env, io, thread};

/// Quits when that program ends, which it does without a word when the launcher takes an update back.
pub fn follow(cx: &mut App) {
    if env::var_os("DUMUSIC_STARTER").is_none() {
        return;
    }
    let ended = Inbox::default();
    let tell = ended.clone();
    thread::spawn(move || {
        let _ = io::copy(&mut io::stdin(), &mut io::sink());
        tell.send(());
    });
    cx.spawn(async move |cx| {
        ended.next().await;
        cx.update(platform::quit);
    })
    .detach();
}
