/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Keeps the screen on. Windows only; the other systems keep their own timeout. The way to do it is from Metrolist's
//! DisplayWakeLock.kt (4b1b3e0be, 21d82f323), GPL-3.0.

/// Windows ties this to the thread that asks, so always from the window's own. It ends with the app at the latest.
#[cfg(windows)]
pub fn stay_awake(on: bool) {
    use windows::Win32::System::Power::{
        ES_CONTINUOUS, ES_DISPLAY_REQUIRED, SetThreadExecutionState,
    };
    let state = if on {
        ES_CONTINUOUS | ES_DISPLAY_REQUIRED
    } else {
        ES_CONTINUOUS
    };
    // SAFETY: it takes flags and touches no memory of ours.
    unsafe { SetThreadExecutionState(state) };
}

#[cfg(not(windows))]
pub fn stay_awake(_: bool) {}
