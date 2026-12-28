/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What a mix is changed with, under its drawing in the Automix overview.

use super::{files, names, sheet::Overview, words};
use crate::{
    api::fork::mix::{Change, Draw, Move, Step},
    components::{
        button::{Button, ButtonKind},
        chip::Chip,
        fork::{
            mix::Inks,
            mix_parts::{Choice, Choose, Face, NumberField, lane_mark, play_face},
        },
        text::Text,
        window_bar::named,
    },
    icons::Icon,
    models::fork::mix::{AnalysisState, Picture, Shape},
    t,
    theme::Theme,
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};

/// Under its title, what a row holds starts here.
const INDENT: f32 = 82.;

/// The curves of a lane that can be drawn.
fn curves(lane: &str) -> &'static [&'static str] {
    match lane {
        "volume" => &["gain"],
        "eq" => &["bassDb", "midDb", "highDb"],
        "effect" => &["lowpassHz", "highpassHz", "noise"],
        "fx" => &["echoSend", "reverbSend", "delaySend"],
        _ => &[],
    }
}

fn curve_name(curve: &str) -> &'static str {
    match curve {
        "gain" => t!(automix_ov_curve_volume),
        "bassDb" => t!(automix_ov_curve_bass),
        "midDb" => t!(automix_ov_curve_mid),
        "highDb" => t!(automix_ov_curve_high),
        "lowpassHz" => t!(automix_ov_curve_lowpass),
        "highpassHz" => t!(automix_ov_curve_highpass),
        "noise" => t!(automix_ov_curve_noise),
        "echoSend" => t!(automix_ov_curve_echo),
        "reverbSend" => t!(automix_ov_curve_reverb),
        _ => t!(automix_ov_curve_delay),
    }
}

/// The button on the window of the mix.
pub(super) fn play_button(
    icon: Icon,
    label: &'static str,
    off: bool,
    cx: &App,
) -> impl StatefulInteractiveElement + IntoElement + use<> {
    play_face("transition-preview", icon, label, off, cx)
}

/// In place of the drawing.
pub(super) fn message(text: String, cx: &App) -> Div {
    let quiet = Theme::current(cx).scheme.on_surface_variant;
    div()
        .w_full()
        .py(px(48.))
        .px(px(16.))
        .flex()
        .justify_center()
        .child(Text::new(text).size(13.).color(quiet))
}

fn small(text: impl Into<SharedString>, cx: &App) -> Text {
    let quiet = Theme::current(cx).scheme.on_surface_variant;
    Text::new(text).size(12.).line_height(16.).color(quiet)
}

fn row(cx: &App) -> Div {
    let rtl = LayoutDirection::global(cx).is_rtl();
    div()
        .w_full()
        .flex()
        .items_start()
        .gap(px(10.))
        .when(rtl, |row| row.flex_row_reverse())
}

/// What stands side by side, on as many lines as it takes.
fn chips(cx: &App) -> Div {
    let rtl = LayoutDirection::global(cx).is_rtl();
    div()
        .flex_1()
        .min_w_0()
        .flex()
        .flex_wrap()
        .items_center()
        .gap(px(6.))
        .when(rtl, |row| row.flex_row_reverse())
}

fn titled(title: &'static str, what: impl IntoElement, cx: &App) -> Div {
    let title = div()
        .w(px(72.))
        .flex_shrink_0()
        .pt(px(6.))
        .child(small(title, cx));
    row(cx).child(title).child(what)
}

type Press = fn(&mut Overview, &mut Context<Overview>);

fn chip(
    id: &'static str,
    label: impl Into<SharedString>,
    disabled: bool,
    press: Press,
    cx: &mut Context<Overview>,
) -> Chip {
    Chip::new(id, label)
        .compact()
        .disabled(disabled)
        .on_click(cx.listener(move |this, _, _, cx| press(this, cx)))
}

impl Overview {
    /// Everything under the legend.
    pub(super) fn controls(&self, cx: &mut Context<Self>) -> Div {
        let column = div().w_full().flex().flex_col().gap(px(10.));
        let column = match self.picture.clone() {
            Some(picture) => column
                .child(self.presets(&picture, cx))
                .child(self.custom(&picture, cx))
                .children(self.draws(&picture).then(|| self.drawing(&picture, cx)))
                .child(self.beat_match(&picture, cx))
                .child(self.window(&picture, cx))
                .child(self.actions(Some(&picture), cx)),
            // Without a picture, what was changed can still go.
            None if self.is_edited() || self.can_undo() => column.child(self.actions(None, cx)),
            None => column,
        };
        column.child(self.files(cx)).child(self.queue(cx))
    }

    /// Whether the drawing's tools are there: while a line is taken up or something is drawn, or to begin with Customize.
    fn draws(&self, picture: &Picture) -> bool {
        picture.kind != "loop"
            && picture.is_analysed
            && (self.line.is_some()
                || picture.lines.iter().any(|it| it.by_hand)
                || (self.customize && !picture.lines.is_empty()))
    }

    fn presets(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let options = picture.presets.iter().enumerate().map(|(index, name)| {
            let label = if name == "auto" && picture.preset == "auto" {
                t!(automix_ov_auto_is, names::short_kind(&picture.kind))
            } else {
                names::style(name).to_owned()
            };
            let picked = name.clone();
            let why = picture.no_loop.as_ref();
            let why = why.filter(|_| name == "loop" && picture.preset != "loop");
            let chip = Chip::new(("transition-preset", index), label)
                .compact()
                .selected(*name == picture.preset)
                .disabled(why.is_some())
                .on_click(cx.listener(move |this, _, _, cx| {
                    this.ask(Change::Preset(picked.clone()), cx);
                }));
            match why {
                Some(why) => named("transition-no-loop", t!(automix_ov_no_loop, why), chip)
                    .into_any_element(),
                None => chip.into_any_element(),
            }
        });
        let options: Vec<_> = options.collect();
        titled(t!(transition_style), chips(cx).children(options), cx)
    }

    fn custom(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let open = self.customize;
        let icon = if open {
            Icon::KeyboardArrowDown
        } else {
            Icon::KeyboardArrowRight
        };
        let block = div().w_full().flex().flex_col().gap(px(6.)).child(
            div().flex().pl(px(INDENT - 12.)).child(
                Button::new("transition-customize", t!(automix_ov_customize))
                    .kind(ButtonKind::Text)
                    .compact()
                    .leading_icon(icon)
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.customize = !this.customize;
                        cx.notify();
                    })),
            ),
        );
        if !open {
            return block;
        }
        let lanes: Vec<_> = picture
            .shapes
            .iter()
            .map(|shape| self.lane(shape, picture, cx))
            .collect();
        block.children(lanes)
    }

    fn lane(&self, shape: &Shape, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let auto = picture.preset == "auto";
        let mut options = shape.names.clone();
        if shape.lane != "looping"
            && picture.is_analysed
            && !options.iter().any(|name| name == "draw")
        {
            options.push("draw".to_owned());
        }
        let choices = options
            .iter()
            .map(|name| Choice {
                name: if name == "draw" && *name != shape.now {
                    t!(automix_ov_draw_lane).into()
                } else {
                    names::shape(name).to_owned().into()
                },
                picked: !auto && *name == shape.now,
                disabled: false,
            })
            .collect();
        let now = if auto {
            t!(transition_length_auto)
        } else {
            names::shape(&shape.now)
        };
        let title = names::lane(&shape.lane).to_owned();
        let (lane, this) = (shape.lane.clone(), cx.weak_entity());
        let choose = Choose::new(
            format!("transition-lane-{lane}"),
            title.clone(),
            now.to_owned(),
            Face::Field,
            choices,
            move |index, _, cx| {
                let _ = this.update(cx, |this, cx| {
                    if options[index] == "draw" {
                        this.start(&lane, curves(&lane).first().copied(), cx);
                    } else {
                        this.ask(Change::Shape(lane.clone(), options[index].clone()), cx);
                    }
                });
            },
        )
        .of(self.pair_name())
        .disabled(matches!(&*picture.preset, "loop" | "none"));
        let rtl = LayoutDirection::global(cx).is_rtl();
        div()
            .w_full()
            .map(|el| {
                if rtl {
                    el.pr(px(INDENT))
                } else {
                    el.pl(px(INDENT))
                }
            })
            .flex()
            .items_center()
            .gap(px(8.))
            .when(rtl, |row| row.flex_row_reverse())
            .child(lane_mark(&shape.lane, cx))
            .child(
                div()
                    .flex_1()
                    .child(Text::new(title).size(12.).line_height(16.)),
            )
            .child(choose)
    }

    /// Which curve is drawn, a part of it over and over, and one step back.
    fn drawing(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let lanes = ["volume", "eq", "effect", "fx"];
        let shown = |lane: &&str| {
            let mut lines = picture.lines.iter().filter(|line| line.lane == **lane);
            let taken = self.line.is_some_and(|line| curves(lane).contains(&line));
            taken || lines.any(|line| line.by_hand || self.customize)
        };
        let drawn = lanes.into_iter().filter(shown).flat_map(curves);
        let lines: Vec<_> = drawn
            .enumerate()
            .map(|(index, &curve)| {
                Chip::new(("transition-curve", index), curve_name(curve))
                    .compact()
                    .bold(self.line == Some(curve))
                    .selected(self.line == Some(curve))
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.line = Some(curve);
                        cx.notify();
                    }))
            })
            .collect();
        let done = chip(
            "transition-curve-done",
            t!(automix_ov_done),
            false,
            |this, cx| {
                this.line = None;
                cx.notify();
            },
            cx,
        )
        .selected(self.line.is_none());
        let unit = if picture.unit == "sec" {
            t!(automix_ov_unit_seconds)
        } else {
            t!(automix_ov_unit_beats)
        };
        let this = cx.weak_entity();
        let part = |id: &'static str, label: &'static str, value: f64, set: fn(&mut Self, f64)| {
            let this = this.clone();
            NumberField::new(id, label, value, move |value, _, cx| {
                let _ = this.update(cx, |this, cx| {
                    set(this, value);
                    cx.notify();
                });
            })
        };
        let from = part(
            "transition-repeat-from",
            t!(automix_ov_repeat_from_label),
            self.repeat.0,
            |this, value| this.repeat.0 = value,
        );
        let every = part(
            "transition-repeat-every",
            t!(automix_ov_repeat_every_label),
            self.repeat.1,
            |this, value| this.repeat.1 = value,
        );
        let repeat = chip(
            "transition-repeat",
            t!(automix_ov_repeat),
            self.line.is_none() || self.repeat.1 <= 0.,
            |this, cx| {
                if let Some(curve) = this.line {
                    let (from, length) = this.repeat;
                    let curve = curve.to_owned();
                    this.draw(
                        Draw::Repeat {
                            curve,
                            from,
                            length,
                        },
                        cx,
                    );
                }
            },
            cx,
        );
        let undo = chip(
            "transition-undo",
            t!(automix_ov_undo),
            !self.can_undo(),
            |this, cx| this.draw(Draw::Undo, cx),
            cx,
        );
        let hint = self.line.map_or_else(
            || t!(automix_ov_pick_line).to_owned(),
            |curve| t!(automix_ov_draw_hint, curve_name(curve).to_lowercase()),
        );
        div()
            .w_full()
            .mt(px(4.))
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(titled(
                t!(automix_ov_draw),
                chips(cx).children(lines).child(done),
                cx,
            ))
            .child(titled(
                "",
                chips(cx)
                    .child(small(t!(automix_ov_repeat_from), cx))
                    .child(from)
                    .child(small(t!(automix_ov_repeat_every), cx))
                    .child(every)
                    .child(small(unit, cx))
                    .child(repeat)
                    .child(undo),
                cx,
            ))
            .child(titled(
                "",
                div().flex_1().min_w_0().child(small(hint, cx)),
                cx,
            ))
    }

    fn beat_match(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let off = matches!(&*picture.preset, "loop" | "none");
        let options = picture
            .beat_matches
            .iter()
            .enumerate()
            .map(|(index, name)| {
                let picked = name.clone();
                Chip::new(
                    ("transition-beat-match", index),
                    names::beat_match(name).to_owned(),
                )
                .compact()
                .selected(*name == picture.beat_match)
                .disabled(off)
                .on_click(cx.listener(move |this, _, _, cx| {
                    this.ask(Change::BeatMatch(picked.clone()), cx);
                }))
            });
        let options: Vec<_> = options.collect();
        titled(t!(transition_beat_match), chips(cx).children(options), cx)
    }

    /// Where the songs meet: 10 ms either way for each, and when the next one is heard.
    fn window(&self, picture: &Picture, cx: &mut Context<Self>) -> Div {
        let why = words::window_off(picture, self.is_heard(cx));
        let off = why.is_some();
        let why: Option<SharedString> = why.map(Into::into);
        let nudge = |outgoing: bool, by: f64, cx: &mut Context<Self>| {
            let id = ["mix-b-less", "mix-b-more", "mix-a-less", "mix-a-more"]
                [usize::from(outgoing) * 2 + usize::from(by > 0.)];
            let step = if by > 0. {
                t!(transition_later)
            } else {
                t!(transition_earlier)
            };
            let (label, name) = match (outgoing, by > 0.) {
                (true, true) => (t!(automix_ov_nudge_a, step), t!(automix_ov_a_later)),
                (true, false) => (t!(automix_ov_nudge_a, step), t!(automix_ov_a_earlier)),
                (false, true) => (t!(automix_ov_nudge_b, step), t!(automix_ov_b_later)),
                (false, false) => (t!(automix_ov_nudge_b, step), t!(automix_ov_b_earlier)),
            };
            let button = Chip::new((id, 0_usize), label)
                .compact()
                .disabled(off)
                .on_click(cx.listener(move |this, _, _, cx| {
                    let to = Move {
                        outgoing,
                        by,
                        step: Step::Nudge,
                    };
                    this.move_song(to, cx);
                }));
            named(id, why.clone().unwrap_or(name.into()), button)
        };
        let auto = chip(
            "transition-unplace",
            t!(transition_length_auto),
            off || !picture.is_placed,
            |this, cx| this.ask(Change::Unplace, cx),
            cx,
        )
        .selected(!picture.is_placed);
        let (this, of) = (cx.weak_entity(), self.pair());
        let late = NumberField::new(
            "transition-late",
            why.clone().unwrap_or(t!(automix_ov_late_label).into()),
            (picture.to.late_sec * 100.).round() / 100.,
            move |seconds, _, cx| {
                let change = Change::Late(seconds.min(60.));
                let _ = this.update(cx, |this, cx| {
                    // The songs may have changed under the field.
                    if this.pair() == of {
                        this.change(change, cx);
                    }
                });
            },
        )
        .of(self.pair_name())
        .disabled(off);
        let row = chips(cx)
            .child(nudge(true, -0.01, cx))
            .child(nudge(true, 0.01, cx))
            .child(nudge(false, -0.01, cx))
            .child(nudge(false, 0.01, cx))
            .child(named(
                "transition-unplace-name",
                why.unwrap_or(t!(automix_ov_unplace_label).into()),
                auto,
            ))
            .child(small(t!(automix_ov_late), cx))
            .child(late)
            .child(small(t!(automix_ov_unit_seconds), cx));
        titled(t!(automix_ov_window), row, cx)
    }

    fn actions(&self, picture: Option<&Picture>, cx: &mut Context<Self>) -> Div {
        let edited = self.is_edited();
        let locked = picture.is_some_and(|it| it.is_locked);
        let button = |id: &'static str, label: &'static str, off: bool| {
            Button::new(id, label)
                .kind(ButtonKind::Text)
                .compact()
                .disabled(off)
        };
        let lock = picture.map(|_| {
            let label = if locked {
                t!(automix_ov_locked)
            } else {
                t!(transition_lock)
            };
            named(
                "transition-lock-name",
                t!(automix_ov_lock_label),
                button("transition-lock", label, !edited).on_click(
                    cx.listener(move |this, _, _, cx| this.change(Change::Lock(!locked), cx)),
                ),
            )
        });
        let badge = edited.then(|| {
            let accent = Inks::current(cx).custom;
            Text::new(t!(transition_style_custom))
                .size(12.)
                .line_height(16.)
                .bold()
                .color(accent)
        });
        let has_tools = picture.is_some_and(|it| self.draws(it));
        let undo = (self.can_undo() && !has_tools).then(|| {
            button("transition-undo-all", t!(automix_ov_undo), false)
                .on_click(cx.listener(|this, _, _, cx| this.draw(Draw::Undo, cx)))
        });
        let note = self.note(cx).map(|note| small(note, cx));
        row(cx)
            .items_center()
            .children(lock)
            .child(
                button("transition-reset", t!(transition_reset), !edited)
                    .on_click(cx.listener(|this, _, _, cx| this.change(Change::Reset, cx))),
            )
            .children(undo)
            .children(badge)
            .child(div().flex_1().min_w_0().children(note))
    }

    fn files(&self, cx: &mut Context<Self>) -> Div {
        let edited = self.is_edited();
        let files = self.files.read(cx);
        let (has_songs, said) = (files.has_songs, files.said.clone());
        let row = chips(cx)
            .child(chip(
                "mix-files-import",
                t!(automix_ov_import),
                false,
                |_, cx| files::import_here(cx),
                cx,
            ))
            .child(chip(
                "mix-files-export-pair",
                t!(automix_ov_export_pair),
                !edited,
                |this, cx| this.export(cx),
                cx,
            ))
            .child(chip(
                "mix-files-export-all",
                t!(automix_ov_export_all),
                false,
                |_, cx| files::export_here(cx),
                cx,
            ))
            .child(chip(
                "mix-files-play",
                t!(mix_files_play),
                !has_songs,
                |_, cx| files::play(cx),
                cx,
            ))
            .children(said.map(|said| small(said, cx)));
        titled(t!(mix_files), row, cx)
    }

    fn queue(&self, cx: &mut Context<Self>) -> Div {
        let analysis = self.analysis();
        let running = analysis.is_some_and(|it| it.state == AnalysisState::Running);
        let press: Press = if running {
            |this, cx| this.analyse(false, cx)
        } else {
            |this, cx| this.analyse(true, cx)
        };
        let label = if running {
            t!(automix_ov_stop_analysing)
        } else {
            t!(automix_ov_analyse_queue)
        };
        let ordered = if self.sorting {
            Some(t!(automix_ov_sorting).into())
        } else {
            self.ordered.clone()
        };
        let analysed = analysis.and_then(|it| words::analysed(&it));
        let analyse = chip(
            "overview-analyse-queue",
            label,
            analysis.is_none(),
            press,
            cx,
        );
        let row = chips(cx)
            .child(chip(
                "overview-best-mix",
                t!(best_mix),
                self.sorting || !self.queue.is_offered,
                Self::sort,
                cx,
            ))
            .child(chip(
                "overview-restore-order",
                t!(restore_order),
                self.sorting || !self.queue.can_restore,
                Self::restore,
                cx,
            ))
            .child(named(
                "overview-analyse-queue-name",
                t!(automix_ov_queue_label),
                analyse,
            ))
            .children(ordered.map(|said| small(said, cx)))
            .children(analysed.map(|said| small(said, cx)));
        titled(t!(automix_ov_queue), row, cx)
    }
}
