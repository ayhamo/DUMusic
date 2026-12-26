/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::names;
use crate::{
    api::fork::mix::{self as api, Change, Move},
    components::{
        button::{Button, ButtonKind},
        chip::Chip,
        fork::mix::{PickRow, Wave},
        icon_button::IconButton,
        menu_parts::SheetGrip,
        sheet::Sheet,
        sheet_lists::SheetSwitch,
        strip::{Strip, StripScroll},
        text::Text,
    },
    icons::Icon,
    models::fork::mix::{Picture, Shape, Transition},
    t,
    theme::typography::Role,
    ui::{fork::on_change, session},
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::rc::Rc;

/// The transition between two songs of the queue: to look at, to change and to listen to.
pub(super) struct TransitionSheet {
    open: bool,
    view: Entity<Transitions>,
}

impl TransitionSheet {
    pub(super) fn new(cx: &mut Context<Self>) -> Self {
        Self {
            open: false,
            view: cx.new(Transitions::new),
        }
    }

    pub(super) fn show(&mut self, cx: &mut Context<Self>) {
        self.open = true;
        self.view.update(cx, Transitions::opened);
        cx.notify();
    }

    fn close(&mut self, cx: &mut Context<Self>) {
        self.open = false;
        self.view.update(cx, Transitions::closed);
        cx.notify();
    }
}

impl Render for TransitionSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let (view, sheet) = (self.view.clone(), cx.weak_entity());
        Sheet::new("transition-sheet")
            .label(t!(transition_title))
            .open(self.open)
            .on_dismiss(move |_, cx| {
                let _ = sheet.update(cx, Self::close);
            })
            .child(move || view.clone())
    }
}

struct Transitions {
    open: bool,
    /// How many songs after the playing one the pair starts.
    ahead: usize,
    /// None until the server has answered, and Some(None) when nothing comes next.
    shown: Option<Option<Transition>>,
    picture: Option<Rc<Picture>>,
    /// Where the preview is, in seconds from the mix's start; Some(None) while it is being prepared.
    preview: Option<Option<f64>>,
    /// The chips of the style, the length and the beat match.
    scrolls: [StripScroll; 3],
    reading: Task<()>,
    playing: Task<()>,
}

impl Transitions {
    fn new(cx: &mut Context<Self>) -> Self {
        on_change("mix", cx, Self::read);
        Self {
            open: false,
            ahead: 0,
            shown: None,
            picture: None,
            preview: None,
            scrolls: Default::default(),
            reading: Task::ready(()),
            playing: Task::ready(()),
        }
    }

    fn opened(&mut self, cx: &mut Context<Self>) {
        self.open = true;
        self.ahead = 0;
        self.shown = None;
        self.picture = None;
        self.scrolls = Default::default();
        self.read(cx);
        cx.notify();
    }

    fn closed(&mut self, cx: &mut Context<Self>) {
        self.open = false;
        self.stop(cx);
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        if !self.open {
            return;
        }
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::transition(&client, self.ahead);
        self.reading = cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| {
                match answer {
                    Ok(upcoming) => this.show(upcoming.transition),
                    Err(error) => session::fail(error, cx),
                }
                cx.notify();
            });
        });
    }

    fn show(&mut self, mut transition: Option<Transition>) {
        let picture = transition.as_mut().and_then(|it| it.picture.take());
        // The same picture again would end a drag that goes on.
        if self.picture.as_deref() != picture.as_ref() {
            self.picture = picture.map(Rc::new);
        }
        self.shown = Some(transition);
    }

    fn step(&mut self, by: isize, cx: &mut Context<Self>) {
        self.stop(cx);
        self.ahead = self.ahead.saturating_add_signed(by);
        self.read(cx);
    }

    fn change(&mut self, change: Change, cx: &mut Context<Self>) {
        self.stop(cx);
        let Some((client, Some(pair))) = session::client(cx).zip(self.shown.as_ref()) else {
            return;
        };
        let request = api::change(&client, pair, change);
        cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| match answer {
                Ok(()) => this.read(cx),
                Err(error) => session::fail(error, cx),
            });
        })
        .detach();
    }

    fn move_song(&mut self, to: Move, cx: &mut Context<Self>) {
        self.stop(cx);
        let Some((client, Some(pair))) = session::client(cx).zip(self.shown.as_ref()) else {
            return;
        };
        let request = api::move_song(&client, pair, self.ahead, to);
        cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| match answer {
                Ok(answer) if answer.moved => this.read(cx),
                Ok(_) => session::toast(t!(transition_limit), cx),
                Err(error) => session::fail(error, cx),
            });
        })
        .detach();
    }

    /// The app's own playback waits while the preview plays; the server sees to that.
    fn play(&mut self, cx: &mut Context<Self>) {
        let Some((client, Some(pair))) = session::client(cx).zip(self.shown.as_ref()) else {
            return;
        };
        let lines = api::preview(&client, pair);
        self.preview = Some(None);
        self.playing = cx.spawn(async move |this, cx| {
            while let Some(line) = lines.next().await {
                let gone = this.update(cx, |this, cx| {
                    if line.failed {
                        session::toast(t!(transition_preview_failed), cx);
                    } else {
                        this.preview = Some(line.at);
                        cx.notify();
                    }
                });
                if gone.is_err() {
                    return;
                }
            }
            let _ = this.update(cx, |this, cx| {
                this.preview = None;
                cx.notify();
            });
        });
        cx.notify();
    }

    fn stop(&mut self, cx: &mut Context<Self>) {
        self.preview = None;
        self.playing = Task::ready(());
        cx.notify();
    }

    fn songs(&self, pair: &Transition, cx: &mut Context<Self>) -> Div {
        let rtl = LayoutDirection::global(cx).is_rtl();
        div()
            .w_full()
            .px(px(4.))
            .flex()
            .items_center()
            .when(rtl, |row| row.flex_row_reverse())
            .child(
                IconButton::new(
                    "transition-previous",
                    Icon::KeyboardArrowLeft,
                    t!(transition_previous_pair),
                )
                .disabled(pair.is_first)
                .on_click(cx.listener(|this, _, _, cx| this.step(-1, cx))),
            )
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(Text::new(t!(transition_title)).role(Role::TitleMedium))
                    .children(
                        [&pair.from_title, &pair.to_title]
                            .map(|title| Text::new(title.clone()).role(Role::BodyMedium).lines(1)),
                    ),
            )
            .child(
                IconButton::new(
                    "transition-next",
                    Icon::KeyboardArrowRight,
                    t!(transition_next_pair),
                )
                .disabled(pair.is_last)
                .on_click(cx.listener(|this, _, _, cx| this.step(1, cx))),
            )
    }

    fn wave(
        &self,
        picture: &Rc<Picture>,
        outgoing: bool,
        movable: bool,
        cx: &mut Context<Self>,
    ) -> Wave {
        let wave = Wave::new(picture.clone(), outgoing).played_at(self.preview.flatten());
        if !movable {
            return wave;
        }
        let this = cx.weak_entity();
        wave.on_move(move |by, _, cx| {
            let to = Move {
                outgoing,
                by,
                exact: false,
            };
            let _ = this.update(cx, |this, cx| this.move_song(to, cx));
        })
    }

    /// 10 ms either way for one song.
    fn nudges(&self, outgoing: bool, cx: &mut Context<Self>) -> Div {
        let button = |id: &'static str, label: &'static str, by: f64, cx: &mut Context<Self>| {
            Button::new((id, usize::from(outgoing)), label)
                .kind(ButtonKind::Text)
                .role(Role::BodySmall)
                .on_click(cx.listener(move |this, _, _, cx| {
                    let to = Move {
                        outgoing,
                        by,
                        exact: true,
                    };
                    this.move_song(to, cx);
                }))
        };
        div()
            .flex()
            .child(button(
                "transition-earlier",
                t!(transition_earlier),
                -0.01,
                cx,
            ))
            .child(button("transition-later", t!(transition_later), 0.01, cx))
    }

    fn overview(&self, picture: &Rc<Picture>, cx: &mut Context<Self>) -> Div {
        let movable = !picture.is_locked && picture.kind != "loop";
        let small = |text: SharedString| Text::new(text).role(Role::BodySmall);
        let (label, playing) = match self.preview {
            None => (t!(transition_preview), false),
            Some(None) => (t!(transition_preview_preparing), true),
            Some(Some(_)) => (t!(transition_preview_stop), true),
        };
        let places = t!(
            transition_places,
            clock(picture.from_sec),
            clock(picture.to_sec)
        );
        div()
            .w_full()
            .px(px(16.))
            .flex()
            .flex_col()
            .gap(px(6.))
            .child(Text::new(headline(picture)).role(Role::TitleSmall))
            .child(small(places.into()))
            .child(
                div()
                    .w_full()
                    .flex()
                    .flex_col()
                    .gap(px(4.))
                    .child(self.wave(picture, true, movable, cx))
                    .child(self.wave(picture, false, movable, cx)),
            )
            .when(movable, |el| {
                el.child(small(t!(transition_drag).into())).child(
                    div()
                        .w_full()
                        .flex()
                        .justify_between()
                        .child(self.nudges(true, cx))
                        .child(self.nudges(false, cx)),
                )
            })
            .when(picture.preset == "loop" && picture.kind != "loop", |el| {
                el.child(small(t!(transition_no_loop).into()))
            })
            .children(picture.notes.iter().map(|note| small(note.clone().into())))
            .child(
                div().flex().child(
                    Button::new("transition-preview", label)
                        .kind(ButtonKind::Text)
                        .on_click(cx.listener(move |this, _, _, cx| {
                            if playing {
                                this.stop(cx);
                            } else {
                                this.play(cx);
                            }
                        })),
                ),
            )
    }

    /// A title over chips, the one that counts now marked.
    fn chips<T: Clone + PartialEq + 'static>(
        &self,
        place: usize,
        title: &'static str,
        options: &[T],
        now: &T,
        name: impl Fn(&T) -> SharedString,
        change: fn(T) -> Change,
        cx: &mut Context<Self>,
    ) -> Div {
        let chips: Vec<_> = options
            .iter()
            .enumerate()
            .map(|(index, option)| {
                let picked = option.clone();
                Chip::new(("transition-chip", place * 100 + index), name(option))
                    .selected(option == now)
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.change(change(picked.clone()), cx);
                    }))
            })
            .collect();
        let row = div().px(px(16.)).gap(px(8.)).items_center().children(chips);
        div()
            .w_full()
            .py(px(4.))
            .child(
                div()
                    .px(px(16.))
                    .child(Text::new(title).role(Role::TitleSmall)),
            )
            .child(Strip::new(
                ("transition-chips", place),
                row,
                self.scrolls[place].clone(),
            ))
    }

    fn shape(shape: &Shape, cx: &mut Context<Self>) -> PickRow {
        let (lane, names) = (shape.lane.clone(), shape.names.clone());
        let this = cx.weak_entity();
        PickRow::new(
            format!("transition-lane-{lane}"),
            names::lane(&lane).to_owned(),
            names::shape(&shape.now).to_owned(),
            names
                .iter()
                .map(|name| names::shape(name).to_owned().into())
                .collect(),
            move |index, _, cx| {
                let change = Change::Shape(lane.clone(), names[index].clone());
                let _ = this.update(cx, |this, cx| this.change(change, cx));
            },
        )
    }

    fn editor(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let open = !picture.is_locked;
        let mut editor = div().w_full();
        if open {
            editor = editor.child(self.chips(
                0,
                t!(transition_style),
                &picture.presets,
                &picture.preset,
                |name| names::style(name).to_owned().into(),
                Change::Preset,
                cx,
            ));
        }
        if open && picture.preset != "loop" {
            editor = editor
                .child(self.chips(
                    1,
                    t!(transition_length),
                    &picture.lengths,
                    &picture.length,
                    |&bars| {
                        if bars == 0 {
                            t!(transition_length_auto).into()
                        } else {
                            t!(transition_bars, bars).into()
                        }
                    },
                    Change::Bars,
                    cx,
                ))
                .child(self.chips(
                    2,
                    t!(transition_beat_match),
                    &picture.beat_matches,
                    &picture.beat_match,
                    |name| names::beat_match(name).to_owned().into(),
                    Change::BeatMatch,
                    cx,
                ));
        }
        if open && picture.preset == "custom" {
            for shape in &picture.shapes {
                editor = editor.child(Self::shape(shape, cx));
            }
        }
        if picture.is_edited {
            let this = cx.weak_entity();
            editor = editor.child(SheetSwitch::new(
                "transition-lock",
                t!(transition_lock),
                t!(transition_lock_description),
                picture.is_locked,
                move |on, _, cx| {
                    let _ = this.update(cx, |this, cx| this.change(Change::Lock(on), cx));
                },
            ));
        }
        if picture.is_edited && open {
            editor = editor.child(
                div().px(px(16.)).flex().child(
                    Button::new("transition-reset", t!(transition_reset))
                        .kind(ButtonKind::Text)
                        .on_click(cx.listener(|this, _, _, cx| this.change(Change::Reset, cx))),
                ),
            );
        }
        editor
    }
}

fn note(text: &'static str) -> Div {
    div()
        .p(px(16.))
        .child(Text::new(text).role(Role::BodyMedium))
}

impl Render for Transitions {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let sheet = div()
            .id("transitions")
            .w_full()
            .pb(px(8.))
            .child(SheetGrip::new(40., 8., 8.));
        match (&self.shown, &self.picture) {
            (None, _) => sheet,
            (Some(None), _) => sheet.child(note(t!(transition_no_next))),
            (Some(Some(pair)), None) => sheet
                .child(self.songs(pair, cx))
                .child(note(t!(transition_not_analysed))),
            (Some(Some(pair)), Some(picture)) => sheet
                .child(self.songs(pair, cx))
                .child(self.overview(picture, cx))
                .child(self.editor(picture, cx)),
        }
    }
}

/// "Blend · 8 bars · 120 → 124 BPM · 16.0 s".
fn headline(picture: &Picture) -> String {
    let (from, to) = (
        picture.from_bpm.round() as i64,
        picture.to_bpm.round() as i64,
    );
    let mut parts = vec![names::kind(&picture.kind).to_owned()];
    if picture.bars > 0 {
        parts.push(t!(transition_bars, picture.bars));
    }
    if from > 0 && to > 0 {
        parts.push(if from == to {
            t!(transition_bpm, from)
        } else {
            t!(transition_bpm_change, from, to)
        });
    }
    parts.push(t!(transition_seconds, format!("{:.1}", picture.seconds)));
    parts.join(" · ")
}

/// "3:12.4".
fn clock(seconds: f64) -> String {
    let all = (seconds.max(0.) * 10.).round() as u64;
    format!("{}:{:02}.{}", all / 600, all / 10 % 60, all % 10)
}

#[cfg(test)]
mod tests {
    use super::clock;

    #[test]
    fn a_place_in_a_song_is_told_to_the_tenth() {
        assert_eq!(clock(192.44), "3:12.4");
        assert_eq!(clock(59.96), "1:00.0");
        assert_eq!(clock(-1.), "0:00.0");
    }
}
