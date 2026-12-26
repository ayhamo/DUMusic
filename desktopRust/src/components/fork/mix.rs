/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use crate::{
    components::{
        Click,
        button::Clickable,
        follow_drag,
        menu::{Menu, MenuItem},
        overlay::Anchor,
        pad_inline,
        text::Text,
    },
    models::fork::mix::Picture,
    theme::{Theme, typography::Role},
};
use gpui_kit::{base::LayoutDirection, prelude::FluentBuilder as _, *};
use std::{
    cell::{Cell, RefCell},
    rc::Rc,
};

const WAVE_HEIGHT: f32 = 72.; // TransitionWaves.kt

type Moved = Rc<dyn Fn(f64, &mut Window, &mut App)>;

/// One song of a transition: its sound, its fader and its bass, over the bars of the mix. Dragged, it says by how many
/// seconds the song should be further on at the mix's start.
#[derive(IntoElement)]
pub struct Wave {
    picture: Rc<Picture>,
    outgoing: bool,
    played_at: Option<f64>,
    moved: Option<Moved>,
}

impl Wave {
    pub fn new(picture: Rc<Picture>, outgoing: bool) -> Self {
        Self {
            picture,
            outgoing,
            played_at: None,
            moved: None,
        }
    }
    pub fn played_at(mut self, at: Option<f64>) -> Self {
        self.played_at = at;
        self
    }
    pub fn on_move(mut self, moved: impl Fn(f64, &mut Window, &mut App) + 'static) -> Self {
        self.moved = Some(Rc::new(moved));
        self
    }
}

/// How far a wave is dragged, in the picture it was drawn from.
#[derive(Default)]
struct Drag {
    of: RefCell<Option<Rc<Picture>>>,
    from: Cell<Option<Pixels>>,
    by: Cell<f32>,
    width: Cell<f32>,
}

/// To the right the song comes later, so less of it has played when the mix starts.
fn seconds_further(dragged: f32, width: f32, span: f64) -> f64 {
    if width <= 0. {
        return 0.;
    }
    f64::from(-dragged / width) * span
}

impl RenderOnce for Wave {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let id = if self.outgoing {
            "transition-from"
        } else {
            "transition-to"
        };
        let c = Theme::current(cx).scheme;
        let color = if self.outgoing { c.primary } else { c.tertiary };
        let (mixed, bar_line, head) = (c.on_surface.opacity(0.08), c.outline_variant, c.on_surface);
        let drag = window
            .use_keyed_state(id, cx, |_, _| Rc::new(Drag::default()))
            .read(cx)
            .clone();
        let known = drag.of.borrow().as_ref().map(Rc::as_ptr);
        if known != Some(Rc::as_ptr(&self.picture)) {
            drag.of.replace(Some(self.picture.clone()));
            drag.from.set(None);
            drag.by.set(0.);
        }
        let (picture, played_at, shift) = (self.picture.clone(), self.played_at, drag.by.get());
        let (outgoing, drawn) = (self.outgoing, drag.clone());
        let span = picture.end - picture.start;
        let drawing = canvas(
            |_, _, _| (),
            move |bounds, (), window, _| {
                let (width, height) = (f32::from(bounds.size.width), f32::from(bounds.size.height));
                drawn.width.set(width);
                let deck = if outgoing { &picture.from } else { &picture.to };
                if span <= 0. || deck.sound.is_empty() || deck.volume.is_empty() {
                    return;
                }
                let x = |sec: f64| ((sec - picture.start) / span) as f32 * width;
                let area = |left: f32, top: f32, width: f32, height: f32| {
                    Bounds::new(
                        bounds.origin + point(px(left), px(top)),
                        size(px(width), px(height)),
                    )
                };
                window.with_content_mask(Some(ContentMask { bounds }), |window| {
                    let (start, end) = (x(0.), x(picture.seconds));
                    window.paint_quad(fill(area(start, 0., end - start, height), mixed));
                    for bar in &picture.bar_lines {
                        window.paint_quad(fill(area(x(*bar) - 0.5, 0., 1., height), bar_line));
                    }
                    let step = width / deck.sound.len() as f32;
                    // On whole pixels, bars that touch would leave gaps or overlap.
                    window.with_pixel_snapping(false, |window| {
                        for (index, sound) in deck.sound.iter().enumerate() {
                            let left = index as f32 * step + shift;
                            // The faders stay where they are while the sound is dragged.
                            let under = ((left / step).max(0.) as usize).min(deck.volume.len() - 1);
                            let tall = sound * height * 0.9;
                            window.paint_quad(fill(
                                area(left, (height - tall) / 2., step, tall),
                                color.opacity(0.15 + 0.45 * deck.volume[under]),
                            ));
                        }
                    });
                    for (values, color, thick) in [
                        (&deck.volume, color, 2.),
                        (&deck.bass, color.opacity(0.6), 1.),
                    ] {
                        let mut path = PathBuilder::stroke(px(thick));
                        let last = values.len().saturating_sub(1).max(1) as f32;
                        for (index, value) in values.iter().enumerate() {
                            let at = bounds.origin
                                + point(
                                    px(index as f32 * width / last),
                                    px((height - thick) * (1. - value) + thick / 2.),
                                );
                            if index == 0 {
                                path.move_to(at);
                            } else {
                                path.line_to(at);
                            }
                        }
                        if let Ok(path) = path.build() {
                            window.paint_path(path, color);
                        }
                    }
                    if let Some(at) = played_at {
                        window.paint_quad(fill(area(x(at) - 1., 0., 2., height), head));
                    }
                });
            },
        )
        .absolute()
        .inset_0();
        let view = window.current_view();
        div()
            .id(id)
            .relative()
            .w_full()
            .h(px(WAVE_HEIGHT))
            .child(drawing)
            .when_some(self.moved, |el, moved| {
                let (press, pulled) = (drag.clone(), drag.clone());
                el.cursor_ew_resize()
                    .on_mouse_down(MouseButton::Left, move |event, _, _| {
                        press.from.set(Some(event.position.x));
                    })
                    .child(follow_drag(
                        move |at, _, cx| {
                            let Some(from) = pulled.from.get() else {
                                return;
                            };
                            if let Some(at) = at {
                                pulled.by.set((at.x - from).into());
                            } else {
                                pulled.from.set(None);
                                pulled.by.set(0.);
                            }
                            cx.notify(view);
                        },
                        move |window, cx| {
                            if drag.from.take().is_none() {
                                return;
                            }
                            let by = seconds_further(drag.by.replace(0.), drag.width.get(), span);
                            if by != 0. {
                                moved(by, window, cx);
                            }
                            cx.notify(view);
                        },
                    ))
            })
    }
}

type Pick = Rc<dyn Fn(usize, &mut Window, &mut App)>;

/// A name, what is picked for it, and a menu of what else there is.
#[derive(IntoElement)]
pub struct PickRow {
    id: SharedString,
    title: SharedString,
    now: SharedString,
    options: Vec<SharedString>,
    pick: Pick,
}

impl PickRow {
    pub fn new(
        id: impl Into<SharedString>,
        title: impl Into<SharedString>,
        now: impl Into<SharedString>,
        options: Vec<SharedString>,
        pick: impl Fn(usize, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id: id.into(),
            title: title.into(),
            now: now.into(),
            options,
            pick: Rc::new(pick),
        }
    }
}

impl RenderOnce for PickRow {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let id = ElementId::Name(self.id);
        let rtl = LayoutDirection::global(cx).is_rtl();
        let open = window.use_keyed_state((id.clone(), "open"), cx, |_, _| false);
        let anchor = window
            .use_keyed_state((id.clone(), "anchor"), cx, |_, _| Anchor::default())
            .read(cx)
            .clone();
        let showing = *open.read(cx);
        let set = |to: bool| {
            let open = open.clone();
            move |cx: &mut App| {
                open.update(cx, |open, cx| {
                    *open = to;
                    cx.notify();
                });
            }
        };
        let (show, hide) = (set(true), set(false));
        let mut menu = Menu::new((id.clone(), "menu"), anchor.clone())
            .open(showing)
            .on_dismiss(move |_, cx| hide(cx));
        for (index, option) in self.options.into_iter().enumerate() {
            let pick = self.pick.clone();
            menu = menu.item(MenuItem::new(option, move |window, cx| {
                pick(index, window, cx);
            }));
        }
        let face = pad_inline(div(), 16., 16., rtl)
            .relative()
            .w_full()
            .py(px(10.))
            .flex()
            .items_center()
            .justify_between()
            .when(rtl, |row| row.flex_row_reverse())
            .child(Text::new(self.title.clone()).role(Role::TitleSmall))
            .child(
                div()
                    .relative()
                    .child(anchor.measure())
                    .child(Text::new(self.now).role(Role::BodyMedium)),
            );
        let click: Click = Box::new(move |_, _, cx| show(cx));
        let row = Clickable {
            id,
            label: self.title,
            face,
            ink: Theme::current(cx).scheme.on_surface,
            radius: 0.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(click),
        }
        .render(window, cx)
        .w_full();
        div().w_full().relative().child(row).child(menu)
    }
}

#[cfg(test)]
mod tests {
    use super::seconds_further;

    #[test]
    fn a_song_dragged_to_the_right_comes_later() {
        assert_eq!(seconds_further(50., 200., 20.), -5.);
        assert_eq!(seconds_further(-50., 200., 20.), 5.);
        assert_eq!(seconds_further(10., 0., 20.), 0., "not drawn yet");
    }
}
