/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What stands around the drawing in the Automix overview.

use super::{
    super::{
        button::Clickable,
        menu::{Menu, MenuItem},
        overlay::{Anchor, Overlay, Timing},
        progress::animation_seconds,
        text::Text,
        window_bar::named,
    },
    mix::Inks,
};
use crate::{
    artwork::Picture as Cover,
    icons::{Icon, icon},
    models::fork::mix::Song,
    theme::{Theme, typography::Role},
};
use gpui_kit::{
    base::{
        LayoutDirection, TestSupportExt as _,
        input::{Input, InputAccessibility, InputEditorStyle, InputEvent, InputState},
    },
    prelude::FluentBuilder as _,
    *,
};
use std::rc::Rc;

/// How long the overview takes to come and to go.
const ENTER: Timing = Timing::new(180, |t| 1. - (1. - t.as_secs_f32() / 0.18).powi(3));
const EXIT: Timing = Timing::new(100, |t| t.as_secs_f32() / 0.1);

/// The overview's card, in the middle of the window and as wide as that lets it be.
#[derive(IntoElement)]
pub struct MixDialog {
    layer: Overlay,
    label: SharedString,
    content: Rc<dyn Fn() -> AnyElement>,
    undo: Option<Undo>,
}

type Undo = Rc<dyn Fn(&mut Window, &mut App)>;

impl MixDialog {
    pub fn new<E: IntoElement>(
        id: &'static str,
        label: impl Into<SharedString>,
        open: bool,
        dismiss: impl Fn(&mut Window, &mut App) + 'static,
        content: impl Fn() -> E + 'static,
    ) -> Self {
        let mut layer = Overlay::new(id);
        layer.open = open;
        layer.dismiss = Some(Rc::new(dismiss));
        Self {
            layer,
            label: label.into(),
            content: Rc::new(move || content().into_any_element()),
            undo: None,
        }
    }
    /// Ctrl+Z, but not in a field: there it is the text's.
    pub fn on_undo(mut self, undo: impl Fn(&mut Window, &mut App) + 'static) -> Self {
        self.undo = Some(Rc::new(undo));
        self
    }
}

impl RenderOnce for MixDialog {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let theme = Theme::current(cx);
        let fill = theme
            .sheet_container
            .unwrap_or(theme.sheet_colors().container);
        let timings = (ENTER, EXIT);
        let id = self.layer.id.clone();
        let Some((frame, content)) =
            self.layer
                .frame(timings, theme, Some(self.content), window, cx)
        else {
            return div().absolute().into_any_element();
        };
        let undo = self.undo;
        let frame = frame.keys(move |event, window, cx| {
            let keys = event.keystroke.modifiers;
            if event.keystroke.key == "z"
                && (keys.control || keys.platform)
                && !keys.shift
                && let Some(undo) = &undo
            {
                cx.stop_propagation();
                undo(window, cx);
            }
        });
        let room = window.viewport_size();
        let shown = frame.progress;
        let body = div()
            .id(id)
            .test_support()
            .occlude()
            .w((room.width - px(32.)).min(px(760.)))
            .max_h(room.height - px(32.))
            .overflow_y_scroll()
            .px(px(20.))
            .pt(px(18.))
            .pb(px(16.))
            .rounded(px(16.))
            .bg(fill)
            .layer_opacity(shown)
            .layer_scale(0.98 + 0.02 * shown)
            .relative()
            .top(px(12. * (1. - shown)))
            .children(content.as_ref().as_ref().map(|content| content()));
        frame.modal(
            gpui_kit::Role::Dialog,
            Some(self.label),
            black().opacity(0.6 * shown),
            body,
            window,
        )
    }
}

/// A song beside the drawing: its cover, its names, and what mixes go by.
#[derive(IntoElement)]
pub struct SongRow {
    id: &'static str,
    song: Option<Song>,
    cover: Cover,
    color: Hsla,
    empty: SharedString,
}

impl SongRow {
    /// `empty` is said when there is no song.
    pub fn new(
        id: &'static str,
        song: Option<Song>,
        cover: Cover,
        color: Hsla,
        empty: impl Into<SharedString>,
    ) -> Self {
        Self {
            id,
            song,
            cover,
            color,
            empty: empty.into(),
        }
    }
}

/// "3:12".
pub fn minutes(seconds: f64) -> String {
    let all = seconds.max(0.).round() as u64;
    format!("{}:{:02}", all / 60, all % 60)
}

impl RenderOnce for SongRow {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let theme = Theme::current(cx);
        let rtl = LayoutDirection::global(cx).is_rtl();
        let quiet = theme.scheme.on_surface_variant;
        let small = |text: String| Text::new(text).role(Role::BodySmall).size(12.).color(quiet);
        let row = div()
            .w_full()
            .min_h(px(40.))
            .flex()
            .items_center()
            .gap(px(12.))
            .when(rtl, |row| row.flex_row_reverse());
        let Some(song) = self.song else {
            return row.child(small(self.empty.into()));
        };
        let key = Inks::current(cx).key;
        let badge = song.camelot.map(|camelot| {
            let badge = div()
                .px(px(9.))
                .py(px(2.))
                .rounded_full()
                .bg(key.opacity(0.2))
                .child(
                    Text::new(camelot)
                        .size(12.)
                        .line_height(16.)
                        .bold()
                        .color(key),
                );
            match song.key {
                Some(name) => named(self.id, name, badge).into_any_element(),
                None => badge.into_any_element(),
            }
        });
        row.child(
            div()
                .w(px(3.))
                .h(px(32.))
                .flex_shrink_0()
                .rounded_full()
                .bg(self.color),
        )
        .child(
            div()
                .size(px(40.))
                .flex_shrink_0()
                .child(self.cover.paint((self.id, 1_usize), 4.)),
        )
        .child(
            div()
                .flex_1()
                .min_w_0()
                .child(
                    Text::new(song.title)
                        .size(14.)
                        .line_height(20.)
                        .bold()
                        .lines(1),
                )
                .child(small(song.artists).lines(1)),
        )
        .children(
            song.bpm
                .map(|bpm| small(format!("{} BPM", bpm.round() as i64)).lines(1)),
        )
        .children(badge)
        .children(song.seconds.map(|seconds| small(minutes(seconds)).lines(1)))
    }
}

/// How a [Choose] looks.
#[derive(Clone, Copy, PartialEq)]
pub enum Face {
    /// In a row of its own, with a border.
    Field,
    /// On the edge of the drawing.
    Pill,
}

#[derive(Clone)]
pub struct Choice {
    pub name: SharedString,
    pub picked: bool,
    pub disabled: bool,
}

type Pick = Rc<dyn Fn(usize, &mut Window, &mut App)>;

/// What is chosen, and a menu of what else there is.
#[derive(IntoElement)]
pub struct Choose {
    id: SharedString,
    label: SharedString,
    now: SharedString,
    face: Face,
    of: SharedString,
    disabled: bool,
    choices: Vec<Choice>,
    pick: Pick,
}

impl Choose {
    pub fn new(
        id: impl Into<SharedString>,
        label: impl Into<SharedString>,
        now: impl Into<SharedString>,
        face: Face,
        choices: Vec<Choice>,
        pick: impl Fn(usize, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            now: now.into(),
            face,
            of: SharedString::default(),
            disabled: false,
            choices,
            pick: Rc::new(pick),
        }
    }
    /// What is chosen for: the menu closes when that is another.
    pub fn of(mut self, of: impl Into<SharedString>) -> Self {
        self.of = of.into();
        self
    }
    pub fn disabled(mut self, disabled: bool) -> Self {
        self.disabled = disabled;
        self
    }
}

impl RenderOnce for Choose {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let id = ElementId::Name(self.id);
        let rtl = LayoutDirection::global(cx).is_rtl();
        let scheme = Theme::current(cx).scheme;
        // What it is open for.
        let open = window.use_keyed_state((id.clone(), "open"), cx, |_, _| None::<SharedString>);
        let anchor = window
            .use_keyed_state((id.clone(), "anchor"), cx, |_, _| Anchor::default())
            .read(cx)
            .clone();
        let showing = open.read(cx).as_ref() == Some(&self.of);
        if !showing {
            open.update(cx, |open, _| *open = None);
        }
        let set = |to: Option<SharedString>| {
            let open = open.clone();
            move |cx: &mut App| {
                let to = to.clone();
                open.update(cx, |open, cx| {
                    *open = to;
                    cx.notify();
                });
            }
        };
        let (show, hide) = (set(Some(self.of)), set(None));
        let mut menu = Menu::new((id.clone(), "menu"), anchor.clone())
            .open(showing)
            .on_dismiss(move |_, cx| hide(cx));
        for (index, choice) in self.choices.into_iter().enumerate() {
            let pick = self.pick.clone();
            menu = menu.item(
                MenuItem::new(choice.name, move |window, cx| pick(index, window, cx))
                    .picked(choice.picked)
                    .disabled(choice.disabled),
            );
        }
        let pill = self.face == Face::Pill;
        let ink = if pill {
            scheme.on_secondary_container
        } else {
            scheme.on_surface
        };
        let ink = if self.disabled { ink.opacity(0.4) } else { ink };
        let text = Text::new(self.now)
            .size(12.)
            .line_height(16.)
            .color(ink)
            .lines(1);
        let face = div()
            .relative()
            .flex()
            .items_center()
            .justify_between()
            .gap(px(6.))
            .when(rtl, |el| el.flex_row_reverse())
            .map(|el| {
                if pill {
                    el.px(px(12.))
                        .py(px(4.))
                        .rounded_full()
                        .bg(scheme.secondary_container)
                } else {
                    el.min_w(px(210.))
                        .px(px(8.))
                        .py(px(4.))
                        .rounded(px(8.))
                        .border_1()
                        .border_color(scheme.outline_variant)
                }
            })
            .child(anchor.measure())
            .child(if pill { text.bold() } else { text })
            .child(icon(Icon::KeyboardArrowDown, 16., ink));
        let button = Clickable {
            id,
            label: self.label,
            face,
            ink: scheme.on_surface,
            radius: if pill { 12. } else { 8. },
            dense: true,
            disabled: self.disabled,
            glass: false,
            checked: None,
            click: Some(Box::new(move |_, _, cx| show(cx))),
        }
        .render(window, cx);
        div()
            .relative()
            .when(pill, |el| el.occlude()) // the drawing under it isn't pressed too
            .child(button)
            .child(menu)
    }
}

/// A small coloured mark: a square for a sound, a bar for a line.
pub fn mark(color: Hsla, bar: bool) -> Div {
    div()
        .w(px(if bar { 3. } else { 10. }))
        .h(px(if bar { 12. } else { 10. }))
        .flex_shrink_0()
        .rounded(px(2.))
        .bg(color)
}

/// The mark of a lane; the volume has one for each song.
pub fn lane_mark(name: &str, cx: &App) -> Div {
    let inks = Inks::current(cx);
    let marks = div().flex().flex_shrink_0().gap(px(1.));
    match inks.lane(name) {
        Some(color) => marks.child(mark(color, true)),
        None => marks.children(inks.songs.map(|color| mark(color, true))),
    }
}

/// The button on the window of the mix.
pub fn play_face(
    id: &'static str,
    symbol: Icon,
    label: &'static str,
    off: bool,
    cx: &App,
) -> impl StatefulInteractiveElement + IntoElement + use<> {
    let scheme = Theme::current(cx).scheme;
    div()
        .id(id)
        .test_support()
        .role(gpui_kit::Role::Button)
        .aria_label(label)
        .occlude()
        .w(px(44.))
        .h(px(30.))
        .flex()
        .items_center()
        .justify_center()
        .rounded(px(12.))
        .bg(scheme.primary)
        .map(|el| {
            if off {
                el.opacity(0.5)
            } else {
                el.cursor_pointer().hover(|el| el.opacity(0.9))
            }
        })
        .child(icon(symbol, 20., scheme.on_primary))
}

/// How far something is, from 0 to 1.
pub fn progress_bar(done: f32, cx: &App) -> Div {
    let scheme = Theme::current(cx).scheme;
    div()
        .w_full()
        .h(px(6.))
        .rounded(px(3.))
        .overflow_hidden()
        .bg(scheme.on_surface.opacity(0.2))
        .child(
            div()
                .h_full()
                .w(relative(done.clamp(0., 1.)))
                .rounded(px(3.))
                .bg(scheme.primary),
        )
}

/// Something is done, and there is no telling how far it is.
#[derive(IntoElement)]
pub struct SlidingBar;

impl RenderOnce for SlidingBar {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let scheme = Theme::current(cx).scheme;
        let at = (animation_seconds("mix-sliding".into(), window, cx) / 1.4).fract();
        div()
            .relative()
            .w_full()
            .h(px(6.))
            .rounded(px(3.))
            .overflow_hidden()
            .bg(scheme.on_surface.opacity(0.2))
            .child(
                div()
                    .absolute()
                    .h_full()
                    .w(relative(0.35))
                    .left(relative(at * 1.35 - 0.35))
                    .rounded(px(3.))
                    .bg(scheme.primary),
            )
    }
}

type Commit = Rc<dyn Fn(f64, &mut Window, &mut App)>;

/// A number to type, told once it is done: with Enter, or by leaving the field.
#[derive(IntoElement)]
pub struct NumberField {
    id: &'static str,
    label: SharedString,
    value: f64,
    of: SharedString,
    disabled: bool,
    commit: Commit,
}

impl NumberField {
    pub fn new(
        id: &'static str,
        label: impl Into<SharedString>,
        value: f64,
        commit: impl Fn(f64, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id,
            label: label.into(),
            value,
            of: SharedString::default(),
            disabled: false,
            commit: Rc::new(commit),
        }
    }
    /// What the number is about: what was typed for something else is dropped.
    pub fn of(mut self, of: impl Into<SharedString>) -> Self {
        self.of = of.into();
        self
    }
    pub fn disabled(mut self, disabled: bool) -> Self {
        self.disabled = disabled;
        self
    }
}

struct Number {
    editor: Entity<InputState>,
    commit: Commit,
    /// What the field was last given to show.
    value: Option<f64>,
    of: SharedString,
    disabled: bool,
    _typed: Subscription,
}

/// What was typed as a number that isn't below 0; a comma is a point.
fn number(typed: &str) -> Option<f64> {
    let number: f64 = typed.trim().replace(',', ".").parse().ok()?;
    (number.is_finite() && number >= 0.).then_some(number)
}

impl RenderOnce for NumberField {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let theme = Theme::current(cx);
        let scheme = theme.scheme.clone();
        let commit = self.commit.clone();
        let state = window.use_keyed_state(self.id, cx, |window, cx| {
            let editor = cx.new(|cx| InputState::new(window, cx));
            let typed = cx.subscribe_in(
                &editor,
                window,
                |this: &mut Number, editor, event: &InputEvent, window, cx| {
                    if !matches!(event, InputEvent::PressEnter { .. } | InputEvent::Blur) {
                        return;
                    }
                    let typed = number(&editor.read(cx).value()).filter(|_| !this.disabled);
                    if let Some(typed) = typed
                        && Some(typed) != this.value
                    {
                        let commit = this.commit.clone();
                        commit(typed, window, cx);
                    }
                    this.value = None; // what counts is shown again
                    cx.notify();
                    window.refresh();
                },
            );
            Number {
                editor,
                commit,
                value: None,
                of: SharedString::default(),
                disabled: false,
                _typed: typed,
            }
        });
        let (editor, changed) = state.update(cx, |state, _| {
            state.commit = self.commit;
            let changed = state.value != Some(self.value) || state.of != self.of;
            state.value = Some(self.value);
            state.of = self.of;
            state.disabled = self.disabled;
            (state.editor.clone(), changed)
        });
        let ink = if self.disabled {
            scheme.on_surface.opacity(0.38)
        } else {
            scheme.on_surface
        };
        editor.update(cx, |editor, cx| {
            if changed {
                editor.set_value(self.value.to_string(), window, cx);
            }
            editor.set_disabled(self.disabled, cx);
            editor.set_accessibility(
                InputAccessibility::new(Some(gpui_kit::Role::TextInput))
                    .with_label(Some(self.label.clone())),
            );
            editor.set_editor_style(InputEditorStyle {
                foreground: ink,
                caret: scheme.primary,
                selection: scheme.primary.opacity(0.4),
                ..InputEditorStyle::default()
            });
        });
        let text = Role::BodySmall.resolve(&theme, Some(12.), None);
        let field = div()
            .id(self.id)
            .test_support()
            .w(px(56.))
            .h(px(28.))
            .px(px(8.))
            .flex()
            .items_center()
            .rounded(px(8.))
            .border_1()
            .border_color(scheme.outline_variant)
            .font(text.font.clone())
            .text_size(text.size)
            .line_height(px(16.))
            .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
            .child(Input::new(&editor));
        named(self.id, self.label, field)
    }
}

#[cfg(test)]
mod tests {
    use super::{minutes, number};

    #[test]
    fn a_song_is_as_long_as_told() {
        assert_eq!(minutes(192.4), "3:12");
        assert_eq!(minutes(-1.), "0:00");
    }

    #[test]
    fn only_a_number_that_is_not_below_nothing_counts() {
        assert_eq!(number(" 2,5 "), Some(2.5));
        assert_eq!(number("0"), Some(0.));
        for typed in ["", "-1", "inf", "a"] {
            assert_eq!(number(typed), None);
        }
    }
}
