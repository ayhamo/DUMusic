/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The Automix overview: its drawing, all it is changed with, and what each asks of the server.

use super::{
    screen::Screen,
    shell_fixture::{artwork, player_data, timeline},
};
use anyhow::{Result, ensure};
use gpui_kit::{test::TestWindowExt as _, *};
use serde_json::{Value, json};
use simpmusic_desktop::ui::fork::overview_renders;
use std::{
    f64::consts::PI,
    sync::{
        Arc, Mutex,
        atomic::{AtomicUsize, Ordering},
    },
    time::Duration,
};

const SIZE: (u32, u32) = (1500, 1000);
const LONG: f64 = 16.;

fn rest(screen: &mut Screen) -> Result<()> {
    for _ in 0..4 {
        screen.app.advance_clock(Duration::from_millis(400));
        screen.draw()?;
    }
    Ok(())
}

/// A band that goes with the beat, the same at each run.
fn band(beat: f64, least: f64, most: f64) -> Vec<f64> {
    let sound = |index: i32| {
        let at = f64::from(index) / 360. * (LONG + 8.);
        let hit = (1. - (at / beat).fract()).powi(3);
        least + (most - least) * hit * (0.7 + 0.3 * (f64::from(index * 7919 % 97) / 97.))
    };
    (0..360).map(sound).collect()
}

fn curve(name: &str, height: impl Fn(f64) -> f64) -> Value {
    let heights: Vec<_> = (0..240).map(|at| height(f64::from(at) / 239.)).collect();
    json!({ "name": name, "heights": heights })
}

fn deck(curves: Vec<Value>, bar: i32, second: f64) -> Value {
    json!({ "low": band(0.5, 0.15, 0.95), "mid": band(0.25, 0.2, 0.6), "high": band(0.125, 0.05, 0.3),
        "curves": curves, "rate": 1.0, "bar": bar, "firstBar": second - 2. * f64::from(bar - 1), "barSec": 2.0, "least": second - 40., "most": second + 30., "lateSec": 0.0 })
}

fn picture() -> Value {
    let down = |at: f64| (at * PI / 2.).cos();
    let swap = |at: f64| if at < 0.5 { 0.78 } else { 0.1 };
    json!({ "kind": "blend", "bars": 8, "fromBpm": 120.0, "toBpm": 122.0, "seconds": LONG, "fromSec": 160.0, "toSec": 32.4,
        "start": -4.0, "end": LONG + 4., "isPlaced": false, "unit": "beat", "reason": "Both songs keep time", "warnings": [], "noLoop": "every bar has singing",
        "isPassed": false, "isAnalysed": true, "hasBuildUp": false, "heardFrom": 160.0,
        "from": deck(vec![curve("volume", down), curve("bass", swap), curve("lowpass", |at| 1. - 0.6 * at)], 81, 160.),
        "to": deck(vec![curve("volume", move |at| down(1. - at)), curve("bass", move |at| swap(1. - at)), curve("reverb", |at| 0.5 - at / 2.)], 17, 32.4),
        "beats": (0..=32).map(|beat| f64::from(beat) * 0.5).collect::<Vec<_>>(), "lines": [],
        "preset": "auto", "length": 0, "beatMatch": "auto", "isLocked": false,
        "shapes": [
            { "lane": "volume", "now": "smooth", "names": ["smooth", "crossfade", "overlap"] },
            { "lane": "eq", "now": "centerBassSwap", "names": ["none", "centerBassSwap", "endBassSwap"] },
            { "lane": "effect", "now": "lpOut", "names": ["none", "lpOut", "hpIn"] },
            { "lane": "fx", "now": "reverbOutEnd", "names": ["none", "reverbOutEnd"] },
            { "lane": "looping", "now": "none", "names": ["none", "loop1", "loop4"] }],
        "presets": ["auto", "custom", "smooth", "rise", "wave", "blend", "slam", "melt", "afterglow", "surge", "dissolve", "none", "loop"],
        "lengths": [0, 2, 4, 8, 16, 32], "beatMatches": ["auto", "sync", "glide", "off"] })
}

/// The same mix with its volumes drawn by hand.
fn drawn() -> Value {
    let mut picture = picture();
    let line = |outgoing: bool, points: [(f64, f64); 3]| {
        let points = points.map(|(sec, height)| json!({ "sec": sec, "height": height }));
        json!({ "curve": "gain", "lane": "volume", "outgoing": outgoing, "points": points, "byHand": true })
    };
    picture["preset"] = "custom".into();
    picture["shapes"][0]["now"] = "draw".into();
    picture["lines"] = json!([
        line(true, [(2., 1.), (8., 0.6), (14., 0.)]),
        line(false, [(2., 0.), (8., 0.6), (14., 1.)]),
    ]);
    picture
}

fn transition(port: u16, playing: &str, picture: Option<Value>, stage: Option<&str>) -> Value {
    let song = |at: usize, camelot: &str, key: &str| {
        let title = ["Night Drive", "Morning Light"][at];
        let id = [playing, "nextsong001"][at];
        json!({ "id": id, "title": title, "artists": "SimpMusic, Guest credit", "artwork": artwork(port, at),
            "bpm": 120.0 + at as f64 * 2., "camelot": camelot, "key": key, "seconds": 200.0 })
    };
    let progress =
        stage.map(|stage| json!({ "stage": stage, "percent": 25, "reason": null, "ofNext": true }));
    let is_drawn = picture.as_ref().is_some_and(|it| it["preset"] == "custom");
    json!({ "transition": { "from": song(0, "8A", "A minor"), "to": song(1, "9A", "E minor"), "isLast": false,
        "isHeard": false, "steps": 0, "fault": null, "unsaved": null, "isEdited": is_drawn, "canUndo": is_drawn,
        "picture": picture, "progress": progress, "queue": { "state": "RUNNING", "before": 2, "now": 1, "failed": 1, "tooLong": 0, "all": 12, "most": 200, "waiting": false } } })
}

fn button(screen: &mut Screen, at: Point<Pixels>, down: bool, button: MouseButton) -> Result<()> {
    screen.update(|w, cx| {
        let event = if down {
            PlatformInput::MouseDown(MouseDownEvent {
                button,
                position: at,
                click_count: 1,
                ..Default::default()
            })
        } else {
            PlatformInput::MouseUp(MouseUpEvent {
                button,
                position: at,
                click_count: 1,
                ..Default::default()
            })
        };
        w.dispatch_event(event, cx);
    })?;
    screen.draw()
}

fn hold(screen: &mut Screen, at: Point<Pixels>) -> Result<()> {
    screen.update(|w, cx| {
        let event = MouseMoveEvent {
            position: at,
            pressed_button: Some(MouseButton::Left),
            ..Default::default()
        };
        w.dispatch_event(PlatformInput::MouseMove(event), cx);
    })?;
    screen.draw()
}

fn drag(screen: &mut Screen, from: Point<Pixels>, by: Point<Pixels>, name: &str) -> Result<()> {
    button(screen, from, true, MouseButton::Left)?;
    hold(screen, from + by)?;
    screen.capture(name, SIZE)?;
    button(screen, from + by, false, MouseButton::Left)
}

/// How often the overview is drawn while the player tells its place 40 times, 50 ms of the song apart.
fn drawn_while_playing(screen: &mut Screen, from_ms: i64) -> Result<usize> {
    screen.event(timeline(from_ms, false));
    rest(screen)?;
    let before = screen.update(|_, cx| overview_renders(cx))?;
    for step in 1..=40 {
        screen.event(timeline(from_ms + step * 50, false));
        screen.paced_draw()?;
    }
    Ok(screen.update(|_, cx| overview_renders(cx))? - before)
}

pub fn run() -> Result<()> {
    let answer = Arc::new(Mutex::new(Value::Null));
    let given = answer.clone();
    let reads = Arc::new(AtomicUsize::new(0));
    let read = reads.clone();
    let (mut screen, fixture, port) = Screen::serving("fork-overview", SIZE, move |path, _| {
        let body = match path.split('?').next()? {
            "/fork/mix/queue" => {
                json!({ "isOffered": true, "canRestore": false, "outlook": "PLANNED" })
            }
            "/fork/mix/transition" => {
                read.fetch_add(1, Ordering::AcqRel);
                given.lock().unwrap().clone()
            }
            "/fork/mix/transition/move" => json!({ "held": null }),
            "/fork/mix/transition/draw" => json!({ "refused": null }),
            "/fork/mix/transition/hear" => json!({ "done": true }),
            "/fork/mix/transition/change" | "/fork/mix/queue/analyse" | "/fork/mix/shown" => {
                Value::Null
            }
            _ => return None,
        };
        Some(("200 OK", body))
    })?;
    let show = |screen: &mut Screen, next: Value| -> Result<()> {
        *answer.lock().unwrap() = next;
        let changed = json!({ "type": "fork", "part": "mix" });
        let before = reads.load(Ordering::Acquire);
        screen.event(serde_json::from_value(changed)?);
        screen.wait("the pair to be read again", |_| {
            Ok(reads.load(Ordering::Acquire) > before)
        })?;
        // Counted as it is asked for: the answer itself is still on its way.
        for _ in 0..10 {
            screen.draw()?;
            std::thread::sleep(Duration::from_millis(10));
        }
        rest(screen)
    };
    let player = player_data(port, true);
    let playing = player["videoId"]
        .as_str()
        .expect("a playing song")
        .to_owned();
    *answer.lock().unwrap() = transition(port, &playing, Some(picture()), None);
    screen.event(serde_json::from_value(player.clone())?);
    screen.event(timeline(158_000, false));
    screen.click("automix")?;
    screen.shown("mix-canvas")?;
    rest(&mut screen)?;
    screen.capture("fork-overview", SIZE)?;

    // Drawn again only for what the time changes in it: the playhead, or the clock once a second.
    let on_picture = drawn_while_playing(&mut screen, 157_000)?;
    ensure!(on_picture >= 40, "the playhead stood still: {on_picture}");
    let far = drawn_while_playing(&mut screen, 60_000)?;
    ensure!((1..=6).contains(&far), "drawn {far} times in two seconds");
    let mut later = transition(port, &playing, Some(picture()), None);
    later["transition"]["steps"] = 1.into();
    show(&mut screen, later)?;
    let later = drawn_while_playing(&mut screen, 157_000)?;
    ensure!(later <= 1, "a later pair was drawn {later} times");
    show(
        &mut screen,
        transition(port, &playing, Some(picture()), None),
    )?;
    screen.event(timeline(158_000, false));
    rest(&mut screen)?;

    screen.click("transition-customize")?;
    rest(&mut screen)?;
    screen.event(timeline(165_000, false));
    rest(&mut screen)?;
    screen.capture("fork-overview-custom", SIZE)?;

    // The upper half is the playing song: to the right by four beats of 120 BPM, so 2 s earlier in it.
    let canvas = screen.bounds("mix-canvas")?.expect("the drawing");
    let second = canvas.size.width / 24.;
    screen.event(timeline(60_000, false));
    rest(&mut screen)?;
    drag(
        &mut screen,
        canvas.origin + point(px(40.), px(40.)),
        point(second * 2.1, px(0.)),
        "fork-overview-drag",
    )?;
    screen.wait("the song to be moved", |_| {
        let body = fixture.body("/fork/mix/transition/move");
        Ok(body.is_some_and(|it| {
            it["outgoing"] == true && it["bySec"] == -2.0 && it["step"] == "BEATS"
        }))
    })?;

    // Far from the mix the player itself goes there.
    screen.click("transition-preview")?;
    screen.wait("the player to go to the mix", |_| {
        let body = fixture.body("/fork/mix/transition/hear");
        Ok(body.is_some_and(|it| it["from"] == playing.as_str() && it["to"] == "nextsong001"))
    })?;
    ensure!(
        fixture.body("/fork/mix/shown") == Some(json!({ "on": true })),
        "the server doesn't know that the overview is open"
    );

    // The pair changes while its song is held, and while a number for it is typed: neither goes to the other pair.
    let asked = |path: &str| fixture.body(path);
    let moved = asked("/fork/mix/transition/move");
    let from = canvas.origin + point(px(40.), px(40.));
    button(&mut screen, from, true, MouseButton::Left)?;
    hold(&mut screen, from + point(second * 4., px(0.)))?;
    show(
        &mut screen,
        transition(port, "othersong01", Some(picture()), None),
    )?;
    hold(&mut screen, from + point(second * 5., px(0.)))?;
    button(
        &mut screen,
        from + point(second * 5., px(0.)),
        false,
        MouseButton::Left,
    )?;
    rest(&mut screen)?;
    ensure!(
        asked("/fork/mix/transition/move") == moved,
        "a drag went to the pair that came under it"
    );
    screen.click("transition-late")?;
    screen.update(|w, cx| w.input("3", cx))?;
    screen.draw()?;
    show(
        &mut screen,
        transition(port, &playing, Some(picture()), None),
    )?;
    screen.update(|w, cx| w.press("enter", cx))?;
    rest(&mut screen)?;
    ensure!(
        asked("/fork/mix/transition/change").is_none(),
        "a number went to the pair that came under it"
    );
    screen.click("transition-late")?;
    screen.update(|w, cx| {
        w.press("ctrl-a", cx);
        w.input("3", cx);
        w.press("enter", cx);
    })?;
    screen.wait("the late entry", |_| {
        let body = fixture.body("/fork/mix/transition/change");
        Ok(body.is_some_and(|it| it["part"] == "LATE" && it["from"] == playing.as_str()))
    })?;

    // While it is heard the player shows the next song already; when it is over, that is read without being told.
    let mut heard = transition(port, &playing, Some(picture()), None);
    heard["transition"]["isHeard"] = true.into();
    heard["transition"]["heardSec"] = 7.0.into();
    *answer.lock().unwrap() = heard;
    let mut next = player.clone();
    next["videoId"] = "nextsong001".into();
    next["isCrossfading"] = true.into();
    screen.event(serde_json::from_value(next.clone())?);
    screen.event(timeline(37_000, false));
    rest(&mut screen)?;
    screen.capture("fork-overview-mixing", SIZE)?;
    let before = reads.load(Ordering::Acquire);
    next["isCrossfading"] = false.into();
    screen.event(serde_json::from_value(next)?);
    screen.wait("the mix's end to be noticed", |_| {
        Ok(reads.load(Ordering::Acquire) > before)
    })?;
    screen.event(serde_json::from_value(player)?);
    screen.event(timeline(60_000, false));

    show(&mut screen, transition(port, &playing, Some(drawn()), None))?;
    screen.click(("transition-curve", 0_usize))?;
    rest(&mut screen)?;
    screen.capture("fork-overview-draw", SIZE)?;
    // The playing song's middle point, 8 s into the mix, two seconds on.
    let half = f32::from(canvas.size.height - px(30.)) / 2.;
    let at = canvas.origin + point(second * 12., px(13. + 0.4 * (half - 4.)));
    drag(
        &mut screen,
        at,
        point(second * 2., px(0.)),
        "fork-overview-point",
    )?;
    screen.wait("the point to be moved", |_| {
        let body = fixture.body("/fork/mix/transition/draw");
        Ok(body.is_some_and(|it| {
            let point = &it["points"][1];
            let close =
                |name: &str, to: f64| point[name].as_f64().is_some_and(|is| (is - to).abs() < 0.1);
            it["step"] == "LINE"
                && it["points"].as_array().is_some_and(|all| all.len() == 3)
                && it["outgoing"] == true
                && close("sec", 10.)
                && close("height", 0.6)
        }))
    })?;
    rest(&mut screen)?;
    button(&mut screen, at, true, MouseButton::Right)?;
    button(&mut screen, at, false, MouseButton::Right)?;
    screen.wait("the point to be deleted", |_| {
        let body = fixture.body("/fork/mix/transition/draw");
        Ok(body.is_some_and(|it| it["step"] == "DELETE" && it["index"] == 1))
    })?;

    // Past the mix's end it stops there.
    let last = canvas.origin + point(second * 18., px(13. + (half - 4.)));
    drag(
        &mut screen,
        last,
        point(second * 3., px(-20.)),
        "fork-overview-end",
    )?;
    screen.wait("the last point to stop at the mix's end", |_| {
        let body = fixture.body("/fork/mix/transition/draw");
        Ok(body.is_some_and(|it| it["step"] == "LINE" && it["points"][2]["sec"] == LONG))
    })?;
    rest(&mut screen)?;
    screen.update(|w, cx| w.press("ctrl-z", cx))?;
    screen.wait("the drawing to be undone", |_| {
        let body = fixture.body("/fork/mix/transition/draw");
        Ok(body.is_some_and(|it| it["step"] == "UNDO"))
    })?;

    // A preset would replace the drawing, so it asks first.
    let changed = fixture.body("/fork/mix/transition/change");
    screen.click(("transition-preset", 2_usize))?;
    screen.shown("alert-dialog-surface")?;
    rest(&mut screen)?;
    screen.capture("fork-overview-replace", SIZE)?;
    ensure!(
        fixture.body("/fork/mix/transition/change") == changed,
        "the drawing went without a yes"
    );
    screen.update(|w, cx| w.press("escape", cx))?;
    rest(&mut screen)?;
    screen.click("transition-lock")?;
    screen.wait("the mix to be locked", |_| {
        let body = fixture.body("/fork/mix/transition/change");
        Ok(body.is_some_and(|it| it["part"] == "LOCK" && it["value"] == "true"))
    })?;

    show(
        &mut screen,
        transition(port, &playing, None, Some("FINDING")),
    )?;
    screen.capture("fork-overview-analysing", SIZE)?;
    screen.click("overview-analyse-queue")?;
    screen.wait("the analysis to stop", |_| {
        Ok(fixture.body("/fork/mix/queue/analyse") == Some(json!({ "on": false })))
    })?;
    Ok(())
}
