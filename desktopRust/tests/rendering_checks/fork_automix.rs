/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Automix from the button in the player's capsule, and our settings together under one heading.

use super::{
    screen::Screen,
    settings_fixture::Kept,
    shell_fixture::{player_data, timeline},
};
use anyhow::{Result, ensure};
use gpui_kit::{test::TestWindowExt as _, *};
use serde_json::json;
use simpmusic_desktop::ui::nav::{self, Route};
use std::{
    sync::{
        Arc,
        atomic::{AtomicBool, Ordering},
    },
    time::Duration,
};

const SIZE: (u32, u32) = (1500, 860);

/// A row that only switches something is found by its switch.
fn switch(key: &'static str) -> ElementId {
    (ElementId::from(key), "switch").into()
}

fn rest(screen: &mut Screen) -> Result<()> {
    for _ in 0..4 {
        screen.app.advance_clock(Duration::from_millis(400));
        screen.draw()?;
    }
    Ok(())
}

pub fn run() -> Result<()> {
    let offered = Arc::new(AtomicBool::new(true));
    let settings = Kept::new();
    settings.change(|kept| {
        for key in [
            "automix_v2",
            "automix_apple_beats",
            "fork_surround_passthrough",
            "fork_crossfade_on_skip",
            "lyrics_duet_sides",
        ] {
            kept["values"][key] = true.into();
        }
    });
    let on = offered.clone();
    let (mut screen, fixture, port) = Screen::serving("fork-automix", SIZE, move |path, body| {
        match path.split('?').next()? {
            "/fork/mix/queue" => Some((
                "200 OK",
                json!({ "isOffered": on.load(Ordering::Acquire), "canRestore": false, "outlook": "PLANNED" }),
            )),
            _ => settings.answer(path, body),
        }
    })?;
    screen.event(serde_json::from_value(player_data(port, true))?);
    screen.event(timeline(20_000, false));

    // Between the volume and the way out, inside a capsule with room for it.
    screen.shown("automix")?;
    rest(&mut screen)?;
    screen.centered_capsule(SIZE.0 as f32)?;
    let button = screen.bounds("automix")?.expect("the button");
    let capsule = screen.bounds("player-capsule")?.expect("the capsule");
    let close = screen.bounds("close-player")?.expect("the way out");
    ensure!(
        button.right() <= close.left() && close.right() <= capsule.right(),
        "{button:?} and {close:?} do not fit in {capsule:?}"
    );
    screen.capture("fork-automix-pill", SIZE)?;
    screen.click("automix")?;
    screen.shown("transition-sheet")?;
    rest(&mut screen)?;
    ensure!(
        screen.bounds("now-playing-panel")?.is_none(),
        "the button opened the player as well"
    );
    screen.update(|w, cx| w.press("escape", cx))?;

    // Without Automix the capsule is as SimpMusic draws it.
    offered.store(false, Ordering::Release);
    screen.event(serde_json::from_value(
        json!({ "type": "fork", "part": "mix" }),
    )?);
    screen.wait("the button to go", |s| Ok(s.bounds("automix")?.is_none()))?;
    rest(&mut screen)?;
    let narrow = screen.bounds("player-capsule")?.expect("the capsule");
    ensure!(
        (capsule.size.width - narrow.size.width - px(48.)).abs() < px(0.5),
        "the capsule kept the button's room: {narrow:?}"
    );

    screen.update(|_, cx| nav::open(Route::Settings, cx))?;
    screen.shown("settings-viewport")?;
    // Each comes into sight after the one before it, and nothing of SimpMusic's between them.
    let ours = [
        ("automix_v2", switch("automix_v2")),
        ("normalize_volume", switch("normalize_volume")),
        ("lyrics_duet_sides", switch("lyrics_duet_sides")),
        ("addons-yours", "addons-yours".into()),
    ];
    for (name, id) in ours {
        for step in 0.. {
            let row = screen.bounds(id.clone())?;
            if row.is_some_and(|row| row.center().y < px(650.)) {
                break;
            }
            ensure!(step < 60, "{name} is not in the section");
            ensure!(
                screen.bounds(switch("crossfade_enabled"))?.is_none(),
                "SimpMusic's Playback stands before {name}"
            );
            screen.update(|w, cx| {
                let down = ScrollDelta::Pixels(point(px(0.), px(-200.)));
                w.scroll("settings-viewport", down, cx);
            })?;
            screen.draw()?;
            screen.draw()?;
        }
        rest(&mut screen)?;
        screen.capture(&format!("fork-settings-{name}"), SIZE)?;
        if name == "automix_v2" {
            screen.click(id.clone())?;
            screen.wait("Automix switched off", |_| {
                Ok(fixture.body("/settings")
                    == Some(json!({ "key": "automix_v2", "value": false })))
            })?;
        }
    }
    Ok(())
}
