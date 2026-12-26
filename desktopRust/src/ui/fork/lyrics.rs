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
}

impl Default for Own {
    fn default() -> Self {
        Self {
            duets: true,
            offsets: Vec::new(),
            picked: 0,
            unsent: Vec::new(),
            writing: None,
        }
    }
}

impl Own {
    /// The one the bar shows: the song's is gone with the song, the output's with the output.
    fn shown(&self) -> Option<usize> {
        let last = self.offsets.len().checked_sub(1)?;
        Some(if self.picked > last { 0 } else { self.picked })
    }

    /// Its offset is not to be changed any more, however soon the next one's is read.
    pub fn song_over(&mut self) {
        self.offsets.retain(|it| it.of != "song");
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
                    (!unsent.is_empty()).then(|| unsent.remove(0))
                });
                let Ok(next) = next else { return };
                let Some(next) = next else {
                    let offsets = api::offsets(&client).await;
                    let _ = lyrics.update(cx, |lyrics, cx| {
                        lyrics.own.writing = None;
                        if lyrics.own.unsent.is_empty() {
                            lyrics.take_offsets(offsets.unwrap_or_default(), cx);
                        } else {
                            lyrics.write_offsets(cx);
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

    /// Never while a change is on its way, which these may not know of yet.
    fn take_offsets(&mut self, offsets: Vec<LyricsOffset>, cx: &mut Context<Self>) {
        if offsets.is_empty() || self.own.writing.is_some() || self.own.offsets == offsets {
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
    let lyrics = lyrics.downgrade();
    *reading = on.then(|| {
        cx.spawn(async move |cx| {
            loop {
                let asked = cx.update(|cx| {
                    let client = session::client(cx).filter(|_| platform::is_on_screen(cx));
                    client.map(|client| api::offsets(&client))
                });
                if let Some(asked) = asked
                    && let Ok(offsets) = asked.await
                    && lyrics
                        .update(cx, |lyrics, cx| lyrics.take_offsets(offsets, cx))
                        .is_err()
                {
                    return;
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
}
