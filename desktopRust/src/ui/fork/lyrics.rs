/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! How much later the lyrics run: an offset for all songs, one for the song and one for the output in use, which are
//! added up. And whether a duet's singers stand on their own sides.

use crate::{
    api::fork::lyrics as api,
    components::fork::lyrics::OffsetTarget,
    models::fork::lyrics::LyricsOffset,
    platform, t,
    ui::{lyrics::state::PlayerLyrics, session},
};
use gpui_kit::*;
use std::{rc::Rc, time::Duration};

/// How often the offsets are read while their bar is there: nobody tells of another output.
const AGAIN: Duration = Duration::from_secs(2);

pub(crate) struct Own {
    pub duets: bool,
    /// Those that apply now, as the server last told them or as they were changed since.
    offsets: Vec<LyricsOffset>,
    picked: usize,
    /// The newest value of each that was changed and is not on its way to the server yet.
    unsent: Vec<LyricsOffset>,
    writing: Option<Task<()>>,
    /// Counts the songs: an answer about the one before is not for this one.
    song: usize,
    /// Held by each that keeps reading the offsets.
    watched: Rc<()>,
}

impl Default for Own {
    fn default() -> Self {
        Self {
            duets: true,
            offsets: Vec::new(),
            picked: 0,
            unsent: Vec::new(),
            writing: None,
            song: 0,
            watched: Rc::default(),
        }
    }
}

impl Own {
    /// The one the bar shows: the song's is gone with the song, the output's with the output.
    fn shown(&self) -> Option<usize> {
        let last = self.offsets.len().checked_sub(1)?;
        Some(if self.picked > last { 0 } else { self.picked })
    }

    /// The offsets are not to be changed any more: the next song has its own, and another whole.
    fn song_over(&mut self) {
        self.song += 1;
        self.offsets.clear();
    }

    fn total(&self) -> i64 {
        self.offsets.iter().map(|it| i64::from(it.offset_ms)).sum()
    }

    fn step(&mut self, step: Option<i32>) {
        let Some(shown) = self.shown() else { return };
        let offset = &mut self.offsets[shown];
        offset.offset_ms = step.map_or(0, |step| offset.offset_ms.saturating_add(step));
        let changed = offset.clone();
        self.unsent.retain(|it| !it.is_for_the_same(&changed));
        self.unsent.push(changed);
    }
}

impl PlayerLyrics {
    pub(crate) fn read_sides(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let sides = api::sides(&client);
        cx.spawn(async move |lyrics, cx| {
            let Ok(sides) = sides.await else { return };
            let _ = lyrics.update(cx, |lyrics, cx| {
                if lyrics.own.duets != sides.duets {
                    lyrics.own.duets = sides.duets;
                    cx.notify();
                }
            });
        })
        .detach();
    }

    /// Another song plays. Its offsets are read at once where they are looked at.
    pub(crate) fn song_over(&mut self, cx: &mut Context<Self>) {
        self.own.song_over();
        if Rc::strong_count(&self.own.watched) > 1
            && let Some(reading) = self.read_offsets(cx)
        {
            reading.detach();
        }
    }

    fn read_offsets(&self, cx: &mut Context<Self>) -> Option<Task<()>> {
        let client = session::client(cx).filter(|_| platform::is_on_screen(cx))?;
        let (offsets, song) = (api::offsets(&client), self.own.song);
        Some(cx.spawn(async move |lyrics, cx| {
            if let Ok(offsets) = offsets.await {
                let _ = lyrics.update(cx, |lyrics, cx| lyrics.take_offsets(offsets, song, cx));
            }
        }))
    }

    /// The server says how much later the lyrics are to run in all.
    pub(crate) fn offset_changed(&mut self, offset: i32, cx: &mut Context<Self>) {
        if self.own.writing.is_none() && self.offset_ms != i64::from(offset) {
            self.offset_ms = i64::from(offset);
            cx.notify();
        }
    }

    pub(crate) fn picked_offset(&self) -> i64 {
        let shown = self.own.shown().map(|at| self.own.offsets[at].offset_ms);
        shown.map_or(self.offset_ms, i64::from)
    }

    /// Moves the lyrics by `step`, or the offset that is picked back to nothing.
    pub fn adjust_offset(&mut self, step: Option<i32>, cx: &mut Context<Self>) {
        if self.own.offsets.is_empty() {
            return;
        }
        self.own.step(step);
        self.offset_ms = self.own.total();
        cx.notify();
        if self.own.writing.is_none() {
            self.write_offsets(cx);
        }
    }

    /// Sends one change after another, and then reads what the server has made of them.
    fn write_offsets(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.own.writing = Some(cx.spawn(async move |lyrics, cx| {
            loop {
                let next = lyrics.update(cx, |lyrics, _| {
                    let unsent = &mut lyrics.own.unsent;
                    let next = (!unsent.is_empty()).then(|| unsent.remove(0));
                    (next, lyrics.own.song)
                });
                let Ok((next, song)) = next else { return };
                let Some(next) = next else {
                    let offsets = api::offsets(&client).await;
                    let _ = lyrics.update(cx, |lyrics, cx| {
                        lyrics.own.writing = None;
                        if !lyrics.own.unsent.is_empty() {
                            lyrics.write_offsets(cx);
                        } else if lyrics.own.song == song {
                            lyrics.take_offsets(offsets.unwrap_or_default(), song, cx);
                        } else if let Some(reading) = lyrics.read_offsets(cx) {
                            reading.detach();
                        }
                    });
                    return;
                };
                if let Err(error) = api::set_offset(&client, &next).await {
                    let _ = lyrics.update(cx, |lyrics, cx| {
                        lyrics.own.unsent.clear();
                        session::fail(error, cx);
                    });
                }
            }
        }));
    }

    /// Those asked for while the song numbered `song` played. Never while a change is on its way, which these may not
    /// know of yet.
    fn take_offsets(&mut self, offsets: Vec<LyricsOffset>, song: usize, cx: &mut Context<Self>) {
        let own = &self.own;
        if offsets.is_empty() || own.song != song || own.writing.is_some() || own.offsets == offsets
        {
            return;
        }
        self.own.offsets = offsets;
        self.offset_ms = self.own.total();
        cx.notify();
    }
}

/// Keeps reading the offsets while `on`.
pub(crate) fn watch_offsets(
    reading: &mut Option<Task<()>>,
    on: bool,
    lyrics: &Entity<PlayerLyrics>,
    cx: &mut App,
) {
    if reading.is_some() == on {
        return;
    }
    *reading = on.then(|| {
        let watched = lyrics.read(cx).own.watched.clone();
        let lyrics = lyrics.downgrade();
        cx.spawn(async move |cx| {
            let _watched = watched;
            loop {
                let Ok(asked) = lyrics.update(cx, |lyrics, cx| lyrics.read_offsets(cx)) else {
                    return;
                };
                if let Some(asked) = asked {
                    asked.await;
                }
                cx.background_executor().timer(AGAIN).await;
            }
        })
    });
}

/// What the offset in the bar is for, and the way to the next one, which calls `touched` too.
pub(crate) fn offset_target(
    lyrics: &Entity<PlayerLyrics>,
    touched: Option<Rc<dyn Fn(&mut App)>>,
    cx: &App,
) -> Option<OffsetTarget> {
    let own = &lyrics.read(cx).own;
    let shown = &own.offsets[own.shown()?];
    let label = match shown.of.as_str() {
        "all" => t!(lyrics_offset_all_songs).into(),
        "song" => t!(lyrics_offset_this_song).into(),
        _ if shown.name.trim().is_empty() => t!(audio_output_bluetooth).into(),
        _ => shown.name.clone().into(),
    };
    let lyrics = lyrics.clone();
    Some(OffsetTarget {
        label,
        next: Rc::new(move |_, cx| {
            if let Some(touched) = &touched {
                touched(cx);
            }
            lyrics.update(cx, |lyrics, cx| {
                let own = &mut lyrics.own;
                own.picked = own
                    .shown()
                    .map_or(0, |shown| (shown + 1) % own.offsets.len());
                cx.notify();
            });
        }),
    })
}

#[cfg(test)]
mod tests {
    use super::{LyricsOffset, Own};

    fn offset(of: &str, offset_ms: i32) -> LyricsOffset {
        LyricsOffset {
            of: of.into(),
            key: String::new(),
            name: String::new(),
            output: String::new(),
            offset_ms,
        }
    }

    #[test]
    fn a_step_changes_the_picked_offset_alone_and_counts_in_the_whole() {
        let mut own = Own {
            offsets: vec![offset("all", 100), offset("song", -300)],
            picked: 1,
            ..Own::default()
        };
        own.step(Some(100));
        own.step(Some(100));
        assert_eq!(own.total(), 0);
        assert_eq!(own.unsent, [offset("song", -100)], "only the newest value");
        own.picked = 0;
        own.step(None);
        assert_eq!(own.unsent, [offset("song", -100), offset("all", 0)]);
        assert_eq!(own.total(), -100);
    }

    #[test]
    fn an_offset_that_is_gone_gives_way_to_the_first() {
        let mut own = Own {
            picked: 2,
            ..Own::default()
        };
        own.step(Some(100));
        assert_eq!((own.shown(), own.total()), (None, 0));
        own.offsets = vec![offset("all", 0), offset("song", 0)];
        assert_eq!(own.shown(), Some(0));
    }

    #[test]
    fn the_next_song_takes_no_step_until_its_offsets_are_read() {
        let mut own = Own {
            offsets: vec![offset("all", 100), offset("song", -300)],
            picked: 1,
            ..Own::default()
        };
        own.step(Some(100));
        own.song_over();
        own.step(Some(100));
        assert_eq!(
            own.unsent,
            [offset("song", -200)],
            "the last song keeps its own"
        );
        assert_eq!((own.shown(), own.song), (None, 1));
    }
}
