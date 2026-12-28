/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The canvas and the best part of the song playing.

mod best_part_sheet;
mod settings;
mod song_sheet;

pub(super) use settings::group;

use super::on_change;
use crate::{
    api,
    artwork::Picture,
    components::{
        Act,
        fork::canvas::{BestPart, MovingCover},
    },
    models::{
        fork::{canvas::Playing, own::is_own},
        player::Timeline,
    },
    t,
    theme::metrics::ARTWORK_RADIUS,
    ui::{
        menus::SongMenu,
        player::{self, NowPlaying, state::Tick},
        session, video,
    },
};
use gpui_kit::*;
use std::rc::Rc;

/// What is known of the song playing, and whether the button to its best part shows.
struct Known {
    now: Entity<NowPlaying>,
    /// The song and its length, without which its best part has no place on the bar.
    song: (Option<String>, i64),
    playing: Playing,
    shown: bool,
    reading: Task<()>,
    _changes: [Subscription; 2],
}
struct Shared(Entity<Known>);
impl Global for Shared {}

pub(in crate::ui) fn install(now: &Entity<NowPlaying>, cx: &mut App) {
    let known = cx.new(|cx| {
        on_change("canvas", cx, Known::read);
        Known {
            _changes: [
                cx.observe(now, |known: &mut Known, _, cx| known.follow(cx)),
                cx.subscribe(now, |known: &mut Known, _, _: &Tick, cx| known.follow(cx)),
            ],
            now: now.clone(),
            song: (None, 0),
            playing: Playing::default(),
            shown: false,
            reading: Task::ready(()),
        }
    });
    cx.set_global(Shared(known));
}

impl Known {
    fn follow(&mut self, cx: &mut Context<Self>) {
        let now = self.now.read(cx);
        let song = (now.player.video_id.clone(), now.timeline.duration_ms);
        if self.song != song {
            if self.song.0 != song.0 {
                self.playing.part = None;
            }
            self.song = song;
            self.read(cx);
        }
        if self.shown != self.is_ahead(cx) {
            self.redraw(cx);
        }
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        let Some((client, id)) = session::client(cx).zip(self.song.0.clone()) else {
            return;
        };
        let playing = api::fork::canvas::playing(&client, &id);
        self.reading = cx.spawn(async move |known, cx| {
            if let Ok(playing) = playing.await {
                let _ = known.update(cx, |known, cx| {
                    if known.playing != playing {
                        known.playing = playing;
                        known.redraw(cx);
                    }
                });
            }
        });
    }

    fn is_ahead(&self, cx: &App) -> bool {
        let now = self.now.read(cx);
        let part = self.playing.part.as_ref();
        self.playing.best_parts // off, only the button goes
            && part.is_some_and(|part| is_ahead(part.button_until_ms, now.timeline))
            && !now.player.is_live
            && !now.player.is_crossfading
    }

    /// The styles draw the best part with the rest of the player.
    fn redraw(&mut self, cx: &mut Context<Self>) {
        self.shown = self.is_ahead(cx);
        self.now.update(cx, |_, cx| cx.notify());
        cx.notify();
    }
}

fn is_ahead(until_ms: i64, time: Timeline) -> bool {
    time.duration_ms > 0 && time.position_ms < until_ms
}

fn playing(cx: &App) -> Playing {
    cx.global::<Shared>().0.read(cx).playing.clone()
}

/// The best part as a player shows it now.
pub(in crate::ui) fn best_part(cx: &App) -> BestPart {
    let Some(known) = cx.try_global::<Shared>().map(|shared| shared.0.read(cx)) else {
        return BestPart::default();
    };
    let Some(part) = &known.playing.part else {
        return BestPart::default();
    };
    let (now, start) = (known.now.clone(), part.start_ms);
    let is_live = now.read(cx).player.is_live;
    let skip: Act = Rc::new(move |_, cx| seek(&now, start, cx));
    BestPart {
        mark: part.mark_at.filter(|_| !is_live),
        skip: known.is_ahead(cx).then_some(skip),
    }
}

/// Draws `view` again too once the best part shows or goes.
pub(in crate::ui) fn redraws<T: 'static>(view: &Entity<T>, cx: &mut App) {
    let known = cx.global::<Shared>().0.clone();
    view.update(cx, |_, cx| {
        cx.observe(&known, |_, _, cx| cx.notify()).detach();
    });
}

fn seek(now: &Entity<NowPlaying>, to_ms: i64, cx: &mut App) {
    now.update(cx, |now, cx| {
        let length = now.timeline.duration_ms;
        if length > 0 {
            now.seek_to(to_ms as f32 / length as f32, cx);
        }
    });
}

/// Fills in what the menu of the song playing can do with its canvas and its best part.
pub(in crate::ui) fn actions(menu: &mut SongMenu, cx: &App) {
    let now = player::state(cx);
    let state = now.read(cx);
    let Some(song) = state.player.video_id.clone() else {
        return;
    };
    if state.player.is_video || is_own(&song) {
        return;
    }
    if playing(cx).has_sources {
        let song = song.clone();
        menu.canvas = Some(Rc::new(move |_, cx| song_sheet::open(song.clone(), cx)));
    }
    menu.best_part = Some(Rc::new(move |_, cx| {
        best_part_sheet::open(song.clone(), cx)
    }));
}

fn source_name(id: &str) -> &'static str {
    match id {
        "apple" => t!(canvas_source_apple),
        "spotify" => t!(canvas_source_spotify),
        _ => t!(canvas_source_video),
    }
}

/// The clip over the cover beside the lyrics, for a song whose canvas is its cover in motion.
pub(in crate::ui) fn moving_cover(window: &mut Window, cx: &mut App) -> Option<MovingCover> {
    let canvas = video::stage(cx).read(cx).animated_artwork().cloned()?;
    let clip = video::places::of_canvas_cut(true, ARTWORK_RADIUS, window, cx)?;
    let artwork = session::artwork(cx);
    Some(MovingCover {
        still: canvas
            .still
            .map_or(Picture::None, |url| Picture::Remote(artwork, url.into())),
        clip: clip.read(cx).picture().into_any_element(),
        radius: ARTWORK_RADIUS,
    })
}

/// Closes a sheet about `song` once another one plays.
fn close_with<T: 'static>(
    song: &str,
    cx: &mut Context<T>,
    close: impl Fn(&mut T, &mut Context<T>) + 'static,
) -> Subscription {
    let song = song.to_owned();
    cx.observe(&player::state(cx), move |sheet, now, cx| {
        if now.read(cx).player.video_id.as_ref() != Some(&song) {
            close(sheet, cx);
        }
    })
}

#[cfg(test)]
mod tests {
    use super::is_ahead;
    use crate::models::player::Timeline;

    #[::core::prelude::v1::test]
    fn the_button_goes_when_its_time_is_over() {
        let at = |position_ms, duration_ms| Timeline {
            position_ms,
            duration_ms,
            ..Timeline::default()
        };
        assert!(is_ahead(58_000, at(57_999, 200_000)));
        assert!(!is_ahead(58_000, at(58_000, 200_000)));
        // Nowhere to skip to before the length is known.
        assert!(!is_ahead(58_000, at(0, 0)));
    }
}
