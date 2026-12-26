/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The add-ons from their row in Settings to the menu of the song playing, over a server that keeps them.

use super::{
    screen::Screen,
    settings_fixture::Kept,
    shell_fixture::{Fixture, player_data},
};
use anyhow::{Result, ensure};
use gpui_kit::{
    test::{TestEventExt as _, TestWindowExt as _},
    *,
};
use serde_json::{Value, json};
use simpmusic_desktop::{
    t,
    ui::{
        menus::{self, SongMenu},
        nav::{self, Route},
    },
};
use std::{
    sync::{Arc, Mutex},
    time::Duration,
};

const SIZE: (u32, u32) = (1500, 860);
const SONG: &str = "4NRXx6U8ABQ";

fn addon(id: &str, name: &str) -> Value {
    json!({ "id": id, "name": name, "host": format!("{id}.example"), "enabled": true, "quality": null,
        "qualities": [{ "value": "LOSSLESS", "label": "Lossless" }], "agent": "FIREFOX", "limits": "AUTOMATIC",
        "usable": true, "pause": null })
}

/// The add-ons as the server keeps them, and the song being saved.
type Addons = Arc<Mutex<(Vec<Value>, Value)>>;

fn answer(addons: &Addons, path: &str, body: &Value) -> Option<Value> {
    let part = path.split('?').next()?.strip_prefix("/fork/addons")?;
    let mut kept = addons.lock().unwrap();
    let (list, saving) = &mut *kept;
    let mut set = |key: &str| {
        for addon in list.iter_mut().filter(|it| it["id"] == body["id"]) {
            addon[key] = body[key].clone();
        }
    };
    Some(match part {
        "" => json!(list),
        "/add" => {
            list.push(addon("third", "Third"));
            json!({ "why": null })
        }
        "/refresh" => json!({ "why": null }),
        "/order" => {
            list.sort_by_key(|it| {
                let ids = body["ids"].as_array().unwrap();
                ids.iter().position(|id| *id == it["id"])
            });
            Value::Null
        }
        "/remove" => {
            list.retain(|it| it["id"] != body["id"]);
            Value::Null
        }
        "/switch" => {
            set("enabled");
            Value::Null
        }
        "/quality" | "/limits" | "/agent" => {
            set(&part[1..]);
            Value::Null
        }
        "/source" if body.is_null() => json!({ "source": null }),
        "/saving" => saving.clone(),
        "/save" => {
            let song = json!({ "videoId": body["videoId"], "step": "loading", "percent": 40, "fileName": null });
            *saving = json!({ "offered": true, "song": song });
            Value::Null
        }
        "/save/cancel" => {
            *saving = json!({ "offered": true, "song": null });
            Value::Null
        }
        _ => Value::Null,
    })
}

struct Stage {
    screen: Screen,
    fixture: Arc<Fixture>,
    addons: Addons,
}

impl Stage {
    fn rest(&mut self) -> Result<()> {
        for _ in 0..4 {
            self.screen.app.advance_clock(Duration::from_millis(400));
            self.screen.draw()?;
        }
        Ok(())
    }

    fn press(&mut self, id: impl Into<ElementId>) -> Result<()> {
        let id = id.into();
        self.screen.shown(id.clone())?;
        self.rest()?;
        self.screen.click(id)
    }

    fn sent(&mut self, route: &str, body: Value) -> Result<()> {
        let fixture = self.fixture.clone();
        self.screen.wait(&format!("{route} with {body}"), |_| {
            Ok(fixture.body(route).as_ref() == Some(&body))
        })
    }

    fn gone(&mut self, id: &'static str) -> Result<()> {
        self.screen
            .wait(&format!("{id} to go"), |s| Ok(s.bounds(id)?.is_none()))
    }

    fn named(&mut self, id: &'static str, label: &str) -> Result<()> {
        self.screen.wait(&format!("{id} called {label}"), |screen| {
            screen.update(|w, _| w.try_find(id).is_some_and(|row| row.label() == Some(label)))
        })
    }

    /// Opens an add-on by the words of its row, which end where its switch begins.
    fn open(&mut self, id: &str) -> Result<()> {
        let switch = SharedString::from(format!("source-{id}"));
        self.screen.shown(switch.clone())?;
        self.rest()?;
        let switch = self.screen.bounds(switch)?.expect("its switch");
        let words = point(switch.left() - px(100.), switch.center().y);
        self.screen.update(|w, cx| {
            w.pointer_down(words, MouseButton::Left, cx);
            w.pointer_up(words, MouseButton::Left, cx);
        })?;
        self.screen.shown("addon-remove")
    }

    fn play(&mut self, port: u16, quality: Value) -> Result<()> {
        let mut player = player_data(port, true);
        player["addon"] = quality;
        self.screen.event(serde_json::from_value(player)?);
        self.rest()
    }
}

pub fn run() -> Result<()> {
    let settings = Kept::new();
    let saving = json!({ "offered": true, "song": null });
    let list = vec![addon("first", "First"), addon("second", "Second")];
    let addons = Arc::new(Mutex::new((list, saving)));
    let kept = addons.clone();
    let (screen, fixture, port) = Screen::serving("fork-addons", SIZE, move |path, body| {
        answer(&kept, path, body)
            .map(|answer| ("200 OK", answer))
            .or_else(|| settings.answer(path, body))
            .or_else(|| match path.split('?').next()? {
                "/menu/state" => Some((
                    "200 OK",
                    json!({ "endlessQueue": false, "crossfade": false, "speed": 1.0, "pitch": 0, "inRoom": false,
                        "queue": { "size": 8, "current": 2, "id": "PLmix1", "album": false } }),
                )),
                "/menu/song" => Some((
                    "200 OK",
                    json!({ "videoId": SONG, "title": "Song", "artists": [{ "id": "UC1", "name": "Artist" }],
                        "thumbnail": null, "liked": false, "downloadState": 0, "isLive": false, "album": null }),
                )),
                _ => None,
            })
    })?;
    let mut stage = Stage {
        screen,
        fixture,
        addons,
    };
    settings_and_sheets(&mut stage)?;
    menu(&mut stage, port)?;
    credits(&mut stage)
}

fn settings_and_sheets(stage: &mut Stage) -> Result<()> {
    stage
        .screen
        .update(|_, cx| nav::open(Route::Settings, cx))?;
    stage.screen.shown("settings-viewport")?;
    for _ in 0..80 {
        let row = stage.screen.bounds("addons-yours")?;
        if row.is_some_and(|row| row.center().y < px(650.)) {
            break;
        }
        stage.screen.update(|w, cx| {
            let down = ScrollDelta::Pixels(point(px(0.), px(-300.)));
            w.scroll("settings-viewport", down, cx);
        })?;
        stage.screen.draw()?;
        stage.screen.draw()?;
    }
    stage.press("addons-yours")?;
    stage.press("source-second")?;
    stage.sent(
        "/fork/addons/switch",
        json!({ "id": "second", "enabled": false }),
    )?;

    stage.press("addon-address")?;
    stage
        .screen
        .update(|w, cx| w.input("https://third.example/key/manifest.json", cx))?;
    stage.press("addon-add")?;
    stage.screen.shown("source-third")?;

    stage.open("first")?;
    stage.press(("addon-quality", 1_usize))?;
    stage.sent(
        "/fork/addons/quality",
        json!({ "id": "first", "quality": "LOSSLESS" }),
    )?;
    stage.press(("addon-limits", 2_usize))?;
    stage.sent(
        "/fork/addons/limits",
        json!({ "id": "first", "limits": "GENTLE" }),
    )?;
    stage.press(("addon-agent", 1_usize))?;
    stage.sent(
        "/fork/addons/agent",
        json!({ "id": "first", "agent": "EDGE" }),
    )?;
    stage.press("addon-remove")?;
    stage.named("addon-remove", t!(addons_remove_sure))?;
    ensure!(
        stage.fixture.count("/fork/addons/remove") == 0,
        "one press removed an add-on"
    );
    stage.press("addon-remove")?;
    stage.gone("addon-remove")?;
    let left = stage.addons.lock().unwrap().0.len();
    ensure!(left == 2, "{left} add-ons are left");
    Ok(())
}

fn menu(stage: &mut Stage, port: u16) -> Result<()> {
    let quality = |from_addon: bool| {
        json!({ "videoId": SONG, "badge": from_addon.then_some("LOSSLESS"), "looking": false, "fromAddon": from_addon,
            "details": from_addon.then_some("FLAC"), "changeable": true })
    };
    let song = serde_json::from_value(json!({ "videoId": SONG, "title": "Song",
        "artists": [{ "id": "UC1", "name": "Artist" }], "isAvailable": true, "isExplicit": false, "thumbnails": [] }))?;
    let playing = SongMenu {
        now_playing: true,
        ..SongMenu::default()
    };
    stage.play(port, quality(true))?;
    stage
        .screen
        .update(|w, cx| menus::song(&song, playing.clone(), w, cx))?;
    stage.named("menu-save-lossless", t!(addons_save))?;
    stage.press("menu-save-lossless")?;
    stage.named("menu-save-lossless", &t!(addons_save_loading, "40%"))?;
    stage.press("menu-save-lossless")?;
    stage.named("menu-save-lossless", t!(addons_save))?;
    stage.play(port, quality(false))?;
    stage.gone("menu-use-youtube")?;
    stage.play(port, quality(true))?;
    stage.press("menu-use-youtube")?;
    stage.sent("/fork/addons/source", json!({ "source": "youtube" }))?;
    stage.gone("menu-song-source")?;

    stage
        .screen
        .update(|w, cx| menus::song(&song, playing, w, cx))?;
    stage.press("menu-song-source")?;
    stage.press(("song-source", 2_usize))?;
    stage.sent("/fork/addons/source", json!({ "source": "third" }))?;
    stage.screen.wait("the sources to go", |s| {
        Ok(s.bounds(("song-source", 0_usize))?.is_none())
    })
}

fn credits(stage: &mut Stage) -> Result<()> {
    stage.screen.update(|_, cx| nav::open(Route::Credits, cx))?;
    stage.screen.shown("credits-based-on")
}
