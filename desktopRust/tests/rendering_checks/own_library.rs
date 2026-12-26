/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The user's own music on Home, in the library, in Search and on pages of its own.

use super::{
    screen::Screen,
    settings_fixture::Kept,
    shell_fixture::{Fixture, artwork, preferences},
};
use anyhow::{Result, ensure};
use gpui_kit::{
    test::{TestEventExt, TestWindowExt},
    *,
};
use serde_json::{Value, json};
use simpmusic_desktop::ui::nav::{self, Route};
use std::sync::{
    Arc, Mutex,
    atomic::{AtomicU16, Ordering},
};

const SIZE: (u32, u32) = (1500, 860);
const PLAYLIST: &str = "own:playlist:nav/p";

fn track(port: u16, i: usize) -> Value {
    json!({"videoId": format!("own:song:nav/{i}"), "title": format!("Song {i}"),
        "artists": [{"id": "own:artist:nav/a", "name": "Someone"}], "isAvailable": true, "isExplicit": false,
        "thumbnails": [{"url": artwork(port, i % 9), "width": 544, "height": 544}]})
}

fn album(port: u16, i: usize) -> Value {
    json!({"type": "album", "id": format!("own:album:nav/{i}"), "title": format!("Album {i}"),
        "artists": ["Someone"], "year": "2001", "artwork": artwork(port, i % 9)})
}

fn answer(port: u16, path: &str, sent: &Value) -> Option<(&'static str, Value)> {
    let (route, query) = path.split_once('?').unwrap_or((path, ""));
    let songs = |from: usize, to: usize| (from..to).map(|i| track(port, i)).collect::<Vec<_>>();
    let albums = |count: usize| (0..count).map(|i| album(port, i)).collect::<Vec<_>>();
    let body = match route.strip_prefix("/fork/own-library")? {
        "/sources" => json!({"version": 1, "sources": [
            {"id": "nav", "name": "Navidrome", "lists": ["Songs", "Albums", "Genres"],
                "songOrders": ["Name", "Newest"], "albumOrders": ["Name", "Random"],
                "needsLogin": false, "scanning": false},
            {"id": "plex", "name": "Plex", "lists": [], "songOrders": [], "albumOrders": [],
                "needsLogin": true, "scanning": false},
        ]}),
        "/list" if query.contains("list=Albums") => {
            json!({"items": albums(12), "genres": [], "next": null})
        }
        "/list" if query.contains("list=Genres") => {
            json!({"items": [], "genres": [{"id": "own:genre:nav/Rock", "name": "Rock"}], "next": null})
        }
        "/list" => {
            let start = if query.contains("offset=100") { 100 } else { 0 };
            let items: Vec<_> = songs(start, start + 100)
                .into_iter()
                .map(|track| json!({"type": "song", "track": track}))
                .collect();
            let next = (start == 0).then(|| json!({"offset": 100, "limit": 100}));
            json!({"items": items, "genres": [], "next": next})
        }
        "/page" => {
            let list = query.contains("playlist");
            json!({"id": if list { PLAYLIST } else { "own:album:nav/0" },
                "kind": if list { "Playlist" } else { "Album" },
                "title": if list { "Road trip" } else { "Album 0" }, "subtitle": "Someone",
                "artwork": artwork(port, 2), "songs": songs(0, 6), "albums": albums(2), "next": null,
                "editable": list, "hasRadio": !list, "canKeep": true})
        }
        "/songs" => json!({"songs": songs(0, 6), "next": null}),
        "/shelves" => json!([
            {"source": "nav", "name": "Navidrome", "order": "Newest", "albums": albums(12)},
            {"source": "plex", "name": "Plex", "order": "MostPlayed", "albums": albums(3)},
        ]),
        "/search" => json!({"few": [{"type": "song", "track": track(port, 1)}, album(port, 1)],
            "songs": [], "albums": [], "artists": []}),
        "/home-order" if sent.is_null() => json!([
            {"id": "nav", "name": "Navidrome", "shown": true},
            {"id": "spotify", "name": null, "shown": false},
            {"id": "youtube", "name": null, "shown": true},
            {"id": "plex", "name": "Plex", "shown": true},
        ]),
        "/radio" => json!({"started": false}),
        _ => json!({"ok": true}),
    };
    Some(("200 OK", body))
}

/// Windows has no renderer for a window that isn't on the screen: there only the steps are checked.
fn picture(screen: &mut Screen, name: &str) -> Result<()> {
    if cfg!(windows) {
        return screen.draw();
    }
    screen.capture(name, SIZE)
}

fn settle(screen: &mut Screen) -> Result<()> {
    for _ in 0..90 {
        screen.draw()?;
    }
    Ok(())
}

fn posted(screen: &mut Screen, fixture: &Fixture, path: &str) -> Result<Value> {
    screen.wait(path, |_| Ok(fixture.count(path) > 0))?;
    Ok(fixture.body(path).unwrap_or_default())
}

fn open(screen: &mut Screen, route: Route) -> Result<()> {
    screen.update(|_, cx| nav::open(route, cx))?;
    settle(screen)
}

/// Drags the first row of the open order sheet under the second.
fn drag_first(screen: &mut Screen) -> Result<()> {
    screen.shown("order-rows")?;
    settle(screen)?;
    let rows = screen.bounds("order-rows")?.expect("the rows");
    let from = rows.origin + point(px(60.), px(26.));
    screen.update(|w, cx| {
        w.pointer_move(from, None, cx);
        w.pointer_down(from, MouseButton::Left, cx);
    })?;
    for step in 1..=8 {
        let at = from + point(px(0.), px(step as f32 * 7.5));
        screen.update(|w, cx| w.pointer_move(at, Some(MouseButton::Left), cx))?;
        screen.draw()?;
    }
    let to = from + point(px(0.), px(60.));
    screen.update(|w, cx| w.pointer_up(to, MouseButton::Left, cx))?;
    settle(screen)
}

pub fn run() -> Result<()> {
    let known = Arc::new(AtomicU16::new(0));
    let order = Arc::new(Mutex::new(Value::Null));
    let (port, settings, ordered) = (known.clone(), Kept::new(), order.clone());
    let (mut screen, fixture, served) = Screen::serving("own-library", SIZE, move |path, sent| {
        let port = port.load(Ordering::Acquire);
        if path.split('?').next() == Some("/search/songs") {
            return Some(("503 Service Unavailable", json!({"error": "Refused"})));
        }
        if path.ends_with("/home-order") && !sent.is_null() {
            *ordered.lock().unwrap() = sent.clone();
        }
        answer(port, path, sent).or_else(|| settings.answer(path, sent))
    })?;
    known.store(served, Ordering::Release);
    screen.shown("own-shelf-nav-Newest")?;
    settle(&mut screen)?;
    picture(&mut screen, "home")?;

    open(&mut screen, Route::Library)?;
    picture(&mut screen, "library-row")?;
    screen.click("own-library")?;
    screen.shown(("own-row", 0_usize))?;
    settle(&mut screen)?;
    picture(&mut screen, "songs")?;
    screen.click(("own-row", 2_usize))?;
    let sent = posted(&mut screen, &fixture, "/fork/own-library/play")?;
    ensure!(
        sent["index"] == 2 && sent["name"] == "Navidrome" && sent["from"].is_null(),
        "{sent}"
    );
    screen.click("own-sort")?;
    settle(&mut screen)?;
    picture(&mut screen, "sort")?;
    screen.update(|w, cx| w.press("escape", cx))?;
    settle(&mut screen)?;
    screen.click(("own-list", 1_usize))?;
    settle(&mut screen)?;
    picture(&mut screen, "albums")?;
    screen.click(("own-source", 1_usize))?;
    settle(&mut screen)?;
    picture(&mut screen, "sign-in-again")?;

    // A song's own artist and album open the same pages.
    open(&mut screen, Route::Album("own:album:nav/0".into()))?;
    screen.shown("own-radio")?;
    picture(&mut screen, "album")?;
    open(&mut screen, Route::Artist(PLAYLIST.into()))?;
    screen.shown("own-order")?;
    picture(&mut screen, "playlist")?;
    screen.click("own-order")?;
    drag_first(&mut screen)?;
    picture(&mut screen, "playlist-order")?;
    screen.click("order-save")?;
    let sent = posted(&mut screen, &fixture, "/fork/own-library/reorder")?;
    ensure!(
        sent["seen"][0] == "own:song:nav/0" && sent["wanted"][0] == "own:song:nav/1",
        "{sent}"
    );
    settle(&mut screen)?;
    screen.click("own-delete")?;
    settle(&mut screen)?;
    picture(&mut screen, "delete")?;
    screen.update(|w, cx| w.press("escape", cx))?;
    settle(&mut screen)?;

    open(&mut screen, Route::Settings)?;
    for _ in 0..60 {
        if screen.bounds("home-order")?.is_some() {
            break;
        }
        screen.update(|w, cx| {
            w.scroll(
                "settings-viewport",
                ScrollDelta::Pixels(point(px(0.), px(-400.))),
                cx,
            )
        })?;
        settle(&mut screen)?;
    }
    screen.click("home-order")?;
    drag_first(&mut screen)?;
    picture(&mut screen, "home-order")?;
    let sent = order.lock().unwrap().clone();
    ensure!(
        sent == json!({"order": ["youtube", "nav", "plex"]}),
        "{sent}"
    );
    screen.update(|w, cx| w.press("escape", cx))?;

    open(&mut screen, Route::Search)?;
    screen.click("search-field")?;
    screen.update(|w, cx| w.input("song", cx))?;
    screen.update(|w, cx| w.press("enter", cx))?;
    screen.shown("own-hit-own:song:nav/1")?;
    settle(&mut screen)?;
    picture(&mut screen, "search")?;

    screen.event(preferences("en", true));
    open(&mut screen, Route::Home)?;
    screen.shown("own-shelf-nav-Newest")?;
    settle(&mut screen)?;
    picture(&mut screen, "offline")
}
