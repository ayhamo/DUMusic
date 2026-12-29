/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the Automix overview is drawn with.

use super::{
    super::follow_drag,
    mix_line::{self, MOST_POINTS, Pen},
};
use crate::{
    models::fork::mix::{Curve, Deck, Held as Why, Picture, Point as Dot},
    theme::Theme,
};
use gpui_kit::{base::TestSupportExt as _, *};
use std::{
    cell::{Cell, RefCell},
    rc::Rc,
};

/// How high the drawing of both songs is.
pub const HEIGHT: f32 = 220.;
const GAP: f32 = 10.;
const LANE: f32 = (HEIGHT - 3. * GAP) / 2.;
/// The line of a curve.
const STROKE: f32 = 2.5;
/// How far from a point it can be caught.
const REACH: f32 = 14.;
/// A press that goes no further is a click.
const STILL: f32 = 3.;
/// What of the sound is seen where the song isn't heard.
const UNHEARD: f32 = 0.25;

/// The colours of the overview that the app's own scheme has no name for.
#[derive(Clone, Copy)]
pub struct Inks {
    pub low: Hsla,
    mid: Hsla,
    /// The mids' edge, and their place in the legend.
    pub mid_edge: Hsla,
    pub high: Hsla,
    /// Of the playing song and the next one: the app's own.
    pub songs: [Hsla; 2],
    eq: Hsla,
    effect: Hsla,
    fx: Hsla,
    looping: Hsla,
    pub playhead: Hsla,
    pub key: Hsla,
    /// What says that a mix was changed by hand.
    pub custom: Hsla,
}

impl Inks {
    pub fn current(cx: &App) -> Self {
        let theme = Theme::current(cx);
        let light = theme.scheme.surface_container_low.l > 0.5;
        // Made for a dark ground: on a light one the bright ones are darkened until they can be seen.
        let ink = |hex: u32| {
            let color = Hsla::from(rgb(hex));
            Hsla {
                l: if light { color.l.min(0.4) } else { color.l },
                ..color
            }
        };
        Self {
            low: ink(0x1432b4),
            mid: ink(0x844c1a),
            mid_edge: ink(0xc68434),
            high: ink(0xcbc3b3),
            songs: [theme.scheme.primary, theme.scheme.tertiary],
            eq: ink(0xffd035),
            effect: ink(0xef97ff),
            fx: ink(0xdadada),
            looping: ink(0xffa500),
            playhead: ink(0x1ed760),
            key: ink(0x1ed7b5),
            custom: ink(0xa779ff),
        }
    }

    /// A lane by the mix file's name; None for the volume, which has each song's own colour.
    pub fn lane(&self, name: &str) -> Option<Hsla> {
        Some(match name {
            "eq" => self.eq,
            "effect" => self.effect,
            "fx" => self.fx,
            "looping" => self.looping,
            _ => return None,
        })
    }

    fn curve(&self, name: &str, outgoing: bool) -> Hsla {
        match name {
            "bass" => self.eq,
            "mid" => self.eq.opacity(0.47),
            "high" => self.eq.opacity(0.67),
            "lowpass" => self.effect,
            "highpass" | "noise" => self.effect.opacity(0.67),
            "echo" => self.fx,
            "reverb" => self.fx.opacity(0.73),
            "delay" => self.fx.opacity(0.53),
            _ => self.songs[usize::from(!outgoing)],
        }
    }
}

/// What a drawing's own name for a curve is called among a deck's curves.
pub fn shown_curve(drawn: &str) -> &str {
    match drawn {
        "gain" => "volume",
        "bassDb" => "bass",
        "midDb" => "mid",
        "highDb" => "high",
        "lowpassHz" => "lowpass",
        "highpassHz" => "highpass",
        "echoSend" => "echo",
        "reverbSend" => "reverb",
        "delaySend" => "delay",
        other => other,
    }
}

/// Where a song goes while it is dragged.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Pull {
    pub outgoing: bool,
    /// Song seconds further on at the mix's start.
    pub by: f64,
    /// The same as far as it is dragged, between the beats too: it settles when it is let go.
    pub seen: f64,
    /// Why it can't go as far as it is dragged.
    pub held: Option<Why>,
    /// Off the beats, with Shift held down.
    pub free: bool,
}

/// What was done to the line that is drawn.
#[derive(Clone, Debug, PartialEq)]
pub enum Stroke {
    /// All points of one song's line anew.
    Line {
        outgoing: bool,
        points: Vec<Dot>,
    },
    Delete {
        outgoing: bool,
        index: usize,
    },
    /// It would have more points than a line can.
    Full,
}

type Pulled = Rc<dyn Fn(Option<Pull>, bool, &mut Window, &mut App)>;
type Drew = Rc<dyn Fn(Stroke, &mut Window, &mut App)>;

/// Both songs of a mix, one over the other: their sound, the bars of the mix and its curves. A song is dragged along, or
/// with a line to draw its points are.
#[derive(IntoElement)]
pub struct MixCanvas {
    picture: Rc<Picture>,
    at: Option<f64>,
    line: Option<SharedString>,
    pulled: Option<Pulled>,
    drew: Option<Drew>,
}

impl MixCanvas {
    pub fn new(picture: Rc<Picture>) -> Self {
        Self {
            picture,
            at: None,
            line: None,
            pulled: None,
            drew: None,
        }
    }
    /// The playhead, in seconds from the mix's start.
    pub fn at(mut self, at: Option<f64>) -> Self {
        self.at = at;
        self
    }
    /// Told where a song is dragged to, and with `true` that it is let go there. None: it is not dragged after all.
    pub fn on_pull(
        mut self,
        pulled: impl Fn(Option<Pull>, bool, &mut Window, &mut App) + 'static,
    ) -> Self {
        self.pulled = Some(Rc::new(pulled));
        self
    }
    /// The curve whose points are shown and moved.
    pub fn draw(
        mut self,
        line: impl Into<SharedString>,
        drew: impl Fn(Stroke, &mut Window, &mut App) + 'static,
    ) -> Self {
        self.line = Some(line.into());
        self.drew = Some(Rc::new(drew));
        self
    }
}

/// What the pointer holds, in the picture it took it from.
enum Held {
    Song {
        outgoing: bool,
        from: Pixels,
    },
    Point {
        outgoing: bool,
        index: usize,
        /// The line as it was when the point was taken.
        base: Vec<Dot>,
        from: (f32, f32),
        /// Made by this very press.
        new: bool,
        moved: bool,
    },
    Pen {
        outgoing: bool,
        base: Vec<Dot>,
        pen: Pen,
        from: (f32, f32),
        start: Dot,
        moved: bool,
    },
}

/// A line as the pointer has left it, until the next picture has it so.
#[derive(Clone, Debug, PartialEq)]
struct Draft {
    outgoing: bool,
    points: Vec<Dot>,
    /// The point that is held.
    lit: Option<usize>,
}

#[derive(Default)]
struct Hand {
    of: RefCell<Option<Rc<Picture>>>,
    held: RefCell<Option<Held>>,
    pull: Cell<Option<Pull>>,
    drafts: RefCell<[Option<Draft>; 2]>,
    hover: Cell<Option<(bool, usize)>>,
    /// The click before was on a point, so the next one can be its second.
    hit: Cell<bool>,
    bounds: Cell<Bounds<Pixels>>,
}

/// The line that is drawn, where it is.
#[derive(Clone, Copy)]
struct Sheet<'a> {
    picture: &'a Picture,
    line: &'a str,
    place: Place,
}

impl Hand {
    /// Forgets all that was done to the picture before.
    fn let_go(&self) {
        self.held.replace(None);
        self.pull.set(None);
        self.drafts.replace([None, None]);
        self.hover.set(None);
    }

    fn put(&self, outgoing: bool, points: Vec<Dot>, lit: Option<usize>) {
        self.drafts.borrow_mut()[usize::from(outgoing)] = Some(Draft {
            outgoing,
            points,
            lit,
        });
    }

    /// The line of a song as it is shown.
    fn points(&self, picture: &Picture, line: &str, outgoing: bool) -> Vec<Dot> {
        if let Some(draft) = &self.drafts.borrow()[usize::from(outgoing)] {
            return draft.points.clone();
        }
        let mut lines = picture.lines.iter();
        lines
            .find(|it| it.curve == line && it.outgoing == outgoing)
            .map_or_else(Vec::new, |it| it.points.clone())
    }

    fn lit(&self, outgoing: bool) -> Option<usize> {
        let drafts = self.drafts.borrow();
        let held = drafts[usize::from(outgoing)].as_ref().and_then(|it| it.lit);
        let hover = self.hover.get().filter(|it| it.0 == outgoing);
        held.or(hover.map(|it| it.1))
    }

    /// The point under the pointer, the nearest one.
    fn caught(&self, on: Sheet, (x, at_y): (f32, f32)) -> Option<(bool, usize)> {
        let mut nearest = None;
        for outgoing in [true, false] {
            let points = self.points(on.picture, on.line, outgoing);
            for (index, point) in points.iter().enumerate() {
                let high = y(shown_curve(on.line), outgoing, point.height);
                let away = (on.place.x(point.sec) - x).hypot(high - at_y);
                if away <= REACH && nearest.is_none_or(|(least, _)| away < least) {
                    nearest = Some((away, (outgoing, index)));
                }
            }
        }
        nearest.map(|(_, point)| point)
    }

    /// Takes the point there or, on the line, a new one; elsewhere the pen. The second click on a point deletes it.
    fn press(&self, on: Sheet, at: (f32, f32), free: bool, second: bool) -> Option<Stroke> {
        self.held.replace(None);
        let hit = self.caught(on, at);
        let again = self.hit.replace(hit.is_some());
        if let Some((outgoing, index)) = hit {
            if second && again {
                return Some(Stroke::Delete { outgoing, index });
            }
            self.held.replace(Some(Held::Point {
                outgoing,
                index,
                base: self.points(on.picture, on.line, outgoing),
                from: at,
                new: false,
                moved: false,
            }));
            return None;
        }
        let sec = on.place.sec(at.0);
        if !(0. ..=on.picture.seconds).contains(&sec) {
            return None;
        }
        let outgoing = at.1 < HEIGHT / 2.;
        let base = self.points(on.picture, on.line, outgoing);
        let start = pointed(on.place, on.line, outgoing, at);
        let near = mix_line::height_at(&base, sec)
            .is_some_and(|it| (y(shown_curve(on.line), outgoing, it) - at.1).abs() <= REACH);
        if !near {
            self.held.replace(Some(Held::Pen {
                outgoing,
                base,
                pen: Pen::default(),
                from: at,
                start,
                moved: false,
            }));
        } else if let Some((points, index)) =
            mix_line::with(&base, mix_line::snapped(on.picture, start, free))
        {
            self.put(outgoing, points.clone(), Some(index));
            self.held.replace(Some(Held::Point {
                outgoing,
                index,
                base: points,
                from: at,
                new: true,
                moved: false,
            }));
        }
        None
    }

    /// Whether there is something new to see.
    fn drag(&self, on: Sheet, at: (f32, f32), free: bool) -> bool {
        let far = |from: &(f32, f32)| (at.0 - from.0).hypot(at.1 - from.1) >= STILL;
        match &mut *self.held.borrow_mut() {
            Some(Held::Point {
                outgoing,
                index,
                base,
                from,
                moved,
                ..
            }) => {
                if !*moved && !far(from) {
                    return false;
                }
                *moved = true;
                let to = pointed(on.place, on.line, *outgoing, at);
                let mut to = mix_line::snapped(on.picture, to, free);
                if !free && mix_line::at_edge(base[*index], on.picture.seconds) {
                    to.sec = base[*index].sec;
                }
                let (points, index) = mix_line::moved(base, *index, to);
                self.put(*outgoing, points, Some(index));
                true
            }
            Some(Held::Pen {
                outgoing,
                base,
                pen,
                from,
                start,
                moved,
            }) => {
                if !*moved && !far(from) {
                    return false;
                }
                // The pen goes where it goes; only the very top and bottom draw it to them.
                let to = |at: Dot| Dot {
                    height: mix_line::snapped(on.picture, at, false).height,
                    ..mix_line::snapped(on.picture, at, true)
                };
                if !*moved {
                    pen.to(to(*start));
                }
                *moved = true;
                pen.to(to(pointed(on.place, on.line, *outgoing, at)));
                self.put(*outgoing, pen.over(base), None);
                true
            }
            _ => false,
        }
    }

    /// What the button came up on. The line stays as it is until the next picture has it so.
    fn release(&self, picture: &Picture, free: bool) -> Option<Stroke> {
        let outgoing = match self.held.take()? {
            Held::Song { .. } => return None,
            Held::Point {
                new: false,
                moved: false,
                ..
            } => return None,
            Held::Point { outgoing, .. } => outgoing,
            Held::Pen {
                outgoing,
                base,
                start,
                moved,
                ..
            } => {
                if !moved {
                    let new = mix_line::snapped(picture, start, free);
                    self.put(outgoing, mix_line::with(&base, new)?.0, None);
                }
                outgoing
            }
        };
        let mut drafts = self.drafts.borrow_mut();
        let draft = &mut drafts[usize::from(outgoing)];
        if draft.as_ref()?.points.len() > MOST_POINTS {
            *draft = None;
            return Some(Stroke::Full);
        }
        let draft = draft.as_mut()?;
        draft.lit = None;
        Some(Stroke::Line {
            outgoing,
            points: draft.points.clone(),
        })
    }
}

/// Where a second and a height are in a drawing so wide.
#[derive(Clone, Copy)]
struct Place {
    width: f32,
    start: f64,
    span: f64,
}

impl Place {
    fn of(picture: &Picture, width: f32) -> Self {
        Self {
            width,
            start: picture.start,
            span: (picture.end - picture.start).max(1e-6),
        }
    }
    fn x(self, sec: f64) -> f32 {
        ((sec - self.start) / self.span) as f32 * self.width
    }
    fn sec(self, x: f32) -> f64 {
        self.start + f64::from(x / self.width.max(1.)) * self.span
    }
}

fn top(outgoing: bool) -> f32 {
    if outgoing { GAP } else { 2. * GAP + LANE }
}

/// The top of a curve's range and how high that is.
fn range(curve: &str, outgoing: bool) -> (f32, f32) {
    let top = top(outgoing);
    if curve == "volume" {
        (top + 3., LANE - 4.)
    } else {
        (top + 2., LANE - 6.)
    }
}

fn y(curve: &str, outgoing: bool, height: f64) -> f32 {
    let (top, span) = range(curve, outgoing);
    top + (1. - height as f32) * span
}

/// Whether a song that is dragged lands on whole beats: where the mix has both songs in time.
fn snaps(picture: &Picture) -> bool {
    picture.beat_match != "off" && !matches!(&*picture.kind, "fade" | "handover" | "bridge")
}

/// To the right a song comes later, so less of it has played when the mix starts. It goes by whole beats from where it
/// was, so that a nudge before stays.
fn pull(picture: &Picture, outgoing: bool, dragged: f32, width: f32, free: bool) -> Pull {
    let (deck, now, bpm) = if outgoing {
        (&picture.from, picture.from_sec, picture.from_bpm)
    } else {
        (&picture.to, picture.to_sec, picture.to_bpm)
    };
    let want = if width > 0. {
        f64::from(-dragged / width) * (picture.end - picture.start) * deck.rate
    } else {
        0.
    };
    let want = if want.is_finite() { want } else { 0. };
    // Already outside, it may come back but not go further.
    let least = (deck.least - now).min(0.);
    let most = (deck.most - now).max(0.);
    let step = if snaps(picture) && !free && bpm > 0. {
        60. / bpm
    } else {
        0.01
    };
    let mut by = (want.clamp(least, most) / step).round() * step;
    if by < least - 1e-6 {
        by += step;
    } else if by > most + 1e-6 {
        by -= step;
    }
    if by < least - 1e-6 || by > most + 1e-6 {
        by = 0.; // no step fits
    }
    let held = if want < least - 0.01 {
        Some(if outgoing {
            Why::PlayedAlready
        } else {
            Why::StartsThere
        })
    } else if want > most + 0.01 {
        Some(if outgoing {
            Why::EndsBeforeFirst
        } else {
            Why::EndsBeforeNext
        })
    } else {
        None
    };
    Pull {
        outgoing,
        by,
        seen: want.clamp(least, most),
        held,
        free,
    }
}

fn pointed(place: Place, line: &str, outgoing: bool, (x, at_y): (f32, f32)) -> Dot {
    let (top, span) = range(shown_curve(line), outgoing);
    Dot {
        sec: place.sec(x),
        height: f64::from((1. - (at_y - top) / span).clamp(0., 1.)),
    }
}

struct Drawing {
    picture: Rc<Picture>,
    at: Option<f64>,
    line: Option<SharedString>,
    hand: Rc<Hand>,
    inks: Inks,
    window: Hsla,
    bar: Hsla,
    ground: Hsla,
    lit: Hsla,
}

impl Drawing {
    fn paint(&self, bounds: Bounds<Pixels>, window: &mut Window) {
        self.hand.bounds.set(bounds);
        let picture = &self.picture;
        let place = Place::of(picture, bounds.size.width.into());
        let area = |left: f32, top: f32, width: f32, height: f32| {
            Bounds::new(
                bounds.origin + point(px(left), px(top)),
                size(px(width), px(height)),
            )
        };
        let (from, until) = (place.x(0.), place.x(picture.seconds));
        window.paint_quad(
            fill(area(from, 2., until - from, HEIGHT - 4.), self.window).corner_radii(px(8.)),
        );
        for (index, beat) in picture.beats.iter().enumerate() {
            let color = if index % 4 == 0 {
                self.bar
            } else {
                self.bar.opacity(0.45)
            };
            window.paint_quad(fill(area(place.x(*beat) - 0.5, 2., 1., HEIGHT - 4.), color));
        }
        for outgoing in [true, false] {
            self.sound(outgoing, place, &area, window);
        }
        for outgoing in [true, false] {
            let drawn = self.line.as_ref().filter(|line| {
                let points = self.hand.points(picture, line, outgoing);
                !points.is_empty()
            });
            for curve in &self.deck(outgoing).curves {
                if drawn.is_some_and(|line| shown_curve(line) == curve.name) {
                    continue; // its points are shown instead
                }
                self.curve(curve, outgoing, place, bounds.origin, window);
            }
        }
        if let Some(at) = self.at {
            window.paint_quad(fill(
                area(place.x(at) - STROKE / 2., 4., STROKE, HEIGHT - 8.),
                self.inks.playhead,
            ));
        }
        if let Some(line) = &self.line {
            let mask = ContentMask {
                bounds: area(from, 0., until - from, HEIGHT),
            };
            window.with_content_mask(Some(mask), |window| {
                self.points(line, place, bounds.origin, window);
            });
        }
    }

    fn deck(&self, outgoing: bool) -> &Deck {
        if outgoing {
            &self.picture.from
        } else {
            &self.picture.to
        }
    }

    fn sound(
        &self,
        outgoing: bool,
        place: Place,
        area: &impl Fn(f32, f32, f32, f32) -> Bounds<Pixels>,
        window: &mut Window,
    ) {
        let deck = self.deck(outgoing);
        let step = place.width / deck.mid.len().max(1) as f32;
        let pull = self
            .hand
            .pull
            .get()
            .filter(|pull| pull.outgoing == outgoing);
        let shift = pull.map_or(0., |pull| {
            place.x(place.start - pull.seen / deck.rate) // to the left as it goes further
        });
        let middle = top(outgoing) + LANE / 2.;
        let most = LANE / 2. - 2.;
        // On whole pixels, columns that touch would leave gaps or overlap.
        let paint = |window: &mut Window| {
            for (values, color, edge) in [
                (&deck.low, self.inks.low, None),
                (&deck.mid, self.inks.mid, Some(self.inks.mid_edge)),
                (&deck.high, self.inks.high, None),
            ] {
                for (index, value) in values.iter().enumerate() {
                    let tall = value * most;
                    if tall < 0.25 {
                        continue;
                    }
                    let left = index as f32 * step + shift;
                    let sec = place.sec(left);
                    let heard = if outgoing {
                        sec <= self.picture.seconds
                    } else {
                        sec >= deck.late_sec
                    };
                    let seen = if heard { 1. } else { UNHEARD };
                    if let Some(edge) = edge {
                        window.paint_quad(fill(
                            area(left, middle - tall - 1., step, 2. * tall + 2.),
                            edge.opacity(seen),
                        ));
                        if !heard {
                            continue; // one see-through colour, not two
                        }
                    }
                    window.paint_quad(fill(
                        area(left, middle - tall, step, 2. * tall),
                        color.opacity(seen),
                    ));
                }
            }
        };
        // One layer: GPUI would look for the place of each of a thousand columns among all the others.
        window.with_pixel_snapping(false, |window| window.paint_layer(paint));
    }

    fn curve(
        &self,
        curve: &Curve,
        outgoing: bool,
        place: Place,
        origin: Point<Pixels>,
        window: &mut Window,
    ) {
        let (from, until) = (place.x(0.), place.x(self.picture.seconds));
        let last = curve.heights.len().saturating_sub(1).max(1) as f32;
        let points = curve.heights.iter().enumerate().map(|(index, height)| {
            (
                from + (until - from) * index as f32 / last,
                y(&curve.name, outgoing, f64::from(*height)),
            )
        });
        stroke(
            points,
            self.inks.curve(&curve.name, outgoing),
            origin,
            window,
        );
    }

    fn points(&self, line: &str, place: Place, origin: Point<Pixels>, window: &mut Window) {
        let curve = shown_curve(line);
        for outgoing in [true, false] {
            let lit = self.hand.lit(outgoing);
            let points = self.hand.points(&self.picture, line, outgoing);
            let at: Vec<_> = points
                .iter()
                .map(|it| (place.x(it.sec), y(curve, outgoing, it.height)))
                .collect();
            let (Some(first), Some(last)) = (at.first(), at.last()) else {
                continue;
            };
            let color = self.inks.curve(curve, outgoing);
            let ends = [
                (place.x(0.), first.1),
                (place.x(self.picture.seconds), last.1),
            ];
            let whole = ends[..1].iter().chain(&at).chain(&ends[1..]).copied();
            stroke(whole, color, origin, window);
            for (index, (x, y)) in at.iter().enumerate() {
                let (round, inside) = if lit == Some(index) {
                    (11., self.lit)
                } else {
                    (10., self.ground)
                };
                let spot = Bounds::new(
                    origin + point(px(x - round / 2.), px(y - round / 2.)),
                    size(px(round), px(round)),
                );
                window.paint_quad(quad(
                    spot,
                    px(round / 2.),
                    inside,
                    px(STROKE),
                    color,
                    BorderStyle::Solid,
                ));
            }
        }
    }
}

fn stroke(
    points: impl Iterator<Item = (f32, f32)>,
    color: Hsla,
    origin: Point<Pixels>,
    window: &mut Window,
) {
    let mut path = PathBuilder::stroke(px(STROKE));
    for (index, (x, y)) in points.enumerate() {
        let at = origin + point(px(x), px(y));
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

impl RenderOnce for MixCanvas {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let scheme = Theme::current(cx).scheme;
        let hand = window
            .use_keyed_state("mix-canvas", cx, |_, _| Rc::new(Hand::default()))
            .read(cx)
            .clone();
        let known = hand.of.borrow().as_ref().map(Rc::as_ptr);
        if known != Some(Rc::as_ptr(&self.picture)) {
            hand.of.replace(Some(self.picture.clone()));
            hand.let_go();
        }
        let drawing = Drawing {
            picture: self.picture.clone(),
            at: self.at,
            line: self.line.clone(),
            hand: hand.clone(),
            inks: Inks::current(cx),
            window: scheme.on_surface.opacity(0.08),
            bar: scheme.outline_variant,
            ground: scheme.surface_container_low,
            lit: scheme.on_surface,
        };
        let view = window.current_view();
        let el = div()
            .id("mix-canvas")
            .test_support()
            .relative()
            .w_full()
            .h(px(HEIGHT))
            .child(
                canvas(
                    |_, _, _| (),
                    move |bounds, (), window, _| {
                        window.with_content_mask(Some(ContentMask { bounds }), |window| {
                            drawing.paint(bounds, window);
                        });
                    },
                )
                .absolute()
                .inset_0(),
            );
        let picture = self.picture;
        let place = {
            let (hand, picture) = (hand.clone(), picture.clone());
            move |at: Point<Pixels>| {
                let bounds = hand.bounds.get();
                let at = at - bounds.origin;
                let place = Place::of(&picture, bounds.size.width.into());
                (place, f32::from(at.x), f32::from(at.y))
            }
        };
        if let Some((line, drew)) = self.line.zip(self.drew) {
            let on = {
                let (picture, line) = (picture.clone(), line.clone());
                move |at: Point<Pixels>, act: &dyn Fn(Sheet, (f32, f32))| {
                    let (place, x, y) = place(at);
                    let sheet = Sheet {
                        picture: &picture,
                        line: &line,
                        place,
                    };
                    act(sheet, (x, y));
                }
            };
            let on = Rc::new(on);
            let grabs = hand.hover.get().is_some();
            let (press, away, over, moved, up) = (
                hand.clone(),
                hand.clone(),
                hand.clone(),
                hand.clone(),
                hand.clone(),
            );
            let (on_press, on_away, on_over) = (on.clone(), on.clone(), on.clone());
            let (down, right) = (drew.clone(), drew.clone());
            return el
                .cursor(if grabs {
                    CursorStyle::OpenHand
                } else {
                    CursorStyle::Crosshair
                })
                .on_mouse_down(MouseButton::Left, move |event, window, cx| {
                    let done = RefCell::new(None);
                    on_press(event.position, &|sheet, at| {
                        let second = event.click_count > 1;
                        done.replace(press.press(sheet, at, event.modifiers.shift, second));
                    });
                    if let Some(stroke) = done.take() {
                        down(stroke, window, cx);
                    }
                    cx.notify(view);
                })
                .on_mouse_down(MouseButton::Right, move |event, window, cx| {
                    let hit = Cell::new(None);
                    on_away(event.position, &|sheet, at| hit.set(away.caught(sheet, at)));
                    if let Some((outgoing, index)) = hit.get() {
                        right(Stroke::Delete { outgoing, index }, window, cx);
                    }
                })
                .on_mouse_move(move |event, _, cx| {
                    if over.held.borrow().is_some() {
                        return;
                    }
                    let hit = Cell::new(None);
                    on_over(event.position, &|sheet, at| hit.set(over.caught(sheet, at)));
                    if over.hover.replace(hit.get()) != hit.get() {
                        cx.notify(view);
                    }
                })
                .child(follow_drag(
                    move |at, window, cx| {
                        if moved.held.borrow().is_none() {
                            return;
                        }
                        if let Some(at) = at {
                            let free = window.modifiers().shift;
                            let seen = Cell::new(false);
                            on(at, &|sheet, at| seen.set(moved.drag(sheet, at, free)));
                            if seen.get() {
                                cx.notify(view);
                            }
                        } else {
                            moved.let_go();
                            cx.notify(view);
                        }
                    },
                    move |window, cx| {
                        if up.held.borrow().is_none() {
                            return;
                        }
                        if let Some(stroke) = up.release(&picture, window.modifiers().shift) {
                            drew(stroke, window, cx);
                        }
                        cx.notify(view);
                    },
                ));
        }
        let Some(told) = self.pulled else {
            return el;
        };
        let (press, moved, up) = (hand.clone(), hand.clone(), hand);
        let let_go = told.clone();
        el.cursor_ew_resize()
            .on_mouse_down(MouseButton::Left, move |event, _, _| {
                let (_, _, y) = place(event.position);
                press.held.replace(Some(Held::Song {
                    outgoing: y < HEIGHT / 2.,
                    from: event.position.x,
                }));
            })
            .child(follow_drag(
                move |at, window, cx| {
                    let Some(Held::Song { outgoing, from }) = *moved.held.borrow() else {
                        return;
                    };
                    let Some(at) = at else {
                        moved.let_go();
                        told(None, false, window, cx);
                        cx.notify(view);
                        return;
                    };
                    let dragged = f32::from(at.x - from);
                    if moved.pull.get().is_none() && dragged.abs() < STILL {
                        return;
                    }
                    let now = pull(
                        &picture,
                        outgoing,
                        dragged,
                        moved.bounds.get().size.width.into(),
                        window.modifiers().shift,
                    );
                    if moved.pull.replace(Some(now)) != Some(now) {
                        told(Some(now), false, window, cx);
                        cx.notify(view);
                    }
                },
                move |window, cx| {
                    if up.held.take().is_none() {
                        return;
                    }
                    // The song stays there until the next picture comes.
                    match up.pull.get() {
                        Some(now) if now.by != 0. => {
                            up.pull.set(Some(Pull {
                                seen: now.by,
                                ..now
                            }));
                            let_go(Some(now), true, window, cx);
                        }
                        _ => {
                            up.pull.set(None);
                            let_go(None, true, window, cx);
                        }
                    }
                    cx.notify(view);
                },
            ))
    }
}

#[cfg(test)]
pub(crate) mod tests {
    use super::{Hand, Place, Sheet, Stroke, pointed, pull, shown_curve, y};
    use crate::models::fork::mix::{Deck, Held, Line, Picture, Point};

    fn deck() -> Deck {
        Deck {
            low: vec![],
            mid: vec![],
            high: vec![],
            curves: vec![],
            rate: 1.,
            bar: Some(81),
            first_bar: 0.,
            bar_sec: 2.,
            least: 80.,
            most: 110.,
            late_sec: 0.,
        }
    }

    pub fn picture() -> Picture {
        Picture {
            kind: "blend".into(),
            bars: 8,
            from_bpm: 120.,
            to_bpm: 120.,
            seconds: 16.,
            from_sec: 100.,
            to_sec: 90.,
            start: -4.,
            end: 20.,
            from: deck(),
            to: deck(),
            beats: vec![],
            is_placed: false,
            unit: "beat".into(),
            lines: vec![Line {
                curve: "gain".into(),
                lane: "volume".into(),
                outgoing: false,
                points: vec![
                    Point {
                        sec: 2.,
                        height: 0.,
                    },
                    Point {
                        sec: 8.,
                        height: 1.,
                    },
                ],
                by_hand: true,
            }],
            reason: None,
            warnings: vec![],
            no_loop: None,
            is_passed: false,
            is_analysed: true,
            has_build_up: false,
            heard_from: 100.,
            preset: "custom".into(),
            length: 0,
            beat_match: "auto".into(),
            is_locked: false,
            shapes: vec![],
            presets: vec![],
            lengths: vec![],
            beat_matches: vec![],
        }
    }

    #[test]
    fn a_song_dragged_to_the_right_comes_later_beat_by_beat() {
        let mut picture = picture();
        let by = |picture: &Picture, dragged, free| pull(picture, true, dragged, 240., free).by;
        assert_eq!(by(&picture, 6., false), -0.5, "one beat of 120 BPM");
        assert_eq!(by(&picture, -21., false), 2.);
        assert_eq!(by(&picture, 2., false), 0.);
        assert!((by(&picture, 4., true) + 0.4).abs() < 1e-6, "with Shift");
        assert_eq!(pull(&picture, true, 10., 0., false).by, 0., "not drawn yet");
        picture.beat_match = "off".into();
        assert!((by(&picture, 4., false) + 0.4).abs() < 1e-6);
        picture.beat_match = "auto".into();
        picture.kind = "fade".into();
        assert!((by(&picture, 4., false) + 0.4).abs() < 1e-6);
    }

    #[test]
    fn the_sound_follows_the_pointer_between_the_beats() {
        let picture = picture();
        let on = pull(&picture, true, 4., 240., false);
        assert_eq!(on.by, -0.5);
        assert!((on.seen + 0.4).abs() < 1e-6, "{on:?}");
        let far = pull(&picture, true, -200., 240., false);
        assert!(
            (far.seen - 10.).abs() < 1e-6,
            "no further than the song can go"
        );
    }

    #[test]
    fn a_song_is_held_where_it_can_go_no_further() {
        let mut picture = picture();
        let far = pull(&picture, true, -200., 240., false);
        assert_eq!((far.by, far.held), (10., Some(Held::EndsBeforeFirst)));
        assert_eq!(pull(&picture, true, -100., 240., false).held, None);
        picture.to.least = 89.8;
        let near = pull(&picture, false, 100., 240., false);
        assert_eq!((near.by, near.held), (0., Some(Held::StartsThere)));
    }

    const WIDTH: f32 = 240.;

    /// Where a second and a height of the next song's volume are.
    fn spot(picture: &Picture, sec: f64, height: f64) -> (f32, f32) {
        (Place::of(picture, WIDTH).x(sec), y("volume", false, height))
    }

    fn sheet(picture: &Picture) -> Sheet<'_> {
        Sheet {
            picture,
            line: "gain",
            place: Place::of(picture, WIDTH),
        }
    }

    fn told(stroke: Option<Stroke>) -> Vec<(f64, f64)> {
        let Some(Stroke::Line {
            outgoing: false,
            points,
        }) = stroke
        else {
            panic!("no line of the next song: {stroke:?}");
        };
        let round = |it: f64| (it * 100.).round() / 100.;
        points
            .iter()
            .map(|it| (round(it.sec), round(it.height)))
            .collect()
    }

    #[test]
    fn a_point_is_caught_where_it_is_drawn() {
        let picture = picture();
        let (hand, on) = (Hand::default(), sheet(&picture));
        let (x, at) = spot(&picture, 8., 1.);
        assert_eq!(hand.caught(on, (x + 13., at)), Some((false, 1)));
        assert_eq!(hand.caught(on, (x + 30., at)), None);
        let other = Sheet {
            line: "midDb",
            ..on
        };
        assert_eq!(hand.caught(other, (x, at)), None);
        let point = pointed(on.place, "gain", false, (x, at));
        assert!((point.sec - 8.).abs() < 1e-4 && (point.height - 1.).abs() < 1e-4);
    }

    #[test]
    fn a_point_dragged_past_the_mix_stops_at_its_end() {
        let picture = picture();
        let (hand, on) = (Hand::default(), sheet(&picture));
        hand.press(on, spot(&picture, 8., 1.), false, false);
        assert!(hand.drag(on, spot(&picture, 19.5, 0.5), false));
        assert_eq!(hand.lit(false), Some(1));
        assert_eq!(told(hand.release(&picture, false)), [(2., 0.), (16., 0.5)]);
        // It stays there for the next press, though the picture is still the old one.
        assert_eq!(hand.caught(on, spot(&picture, 16., 0.5)), Some((false, 1)));
    }

    #[test]
    fn a_press_on_the_line_makes_a_point_and_drags_it() {
        let picture = picture();
        let (hand, on) = (Hand::default(), sheet(&picture));
        hand.press(on, spot(&picture, 5., 0.5), false, false);
        assert!(hand.drag(on, spot(&picture, 6., 0.25), false));
        let line = told(hand.release(&picture, false));
        assert_eq!(line, [(2., 0.), (6., 0.25), (8., 1.)]);
    }

    #[test]
    fn a_click_beside_the_line_makes_a_point_and_a_drag_draws() {
        let picture = picture();
        let (hand, on) = (Hand::default(), sheet(&picture));
        hand.press(on, spot(&picture, 12., 0.3), false, false);
        assert!(!hand.drag(on, spot(&picture, 12.05, 0.3), false));
        let line = told(hand.release(&picture, false));
        assert_eq!(line, [(2., 0.), (8., 1.), (12., 0.3)]);

        hand.let_go();
        hand.press(on, spot(&picture, 7., 0.2), false, false);
        for step in 1..=30 {
            hand.drag(on, spot(&picture, 7. + f64::from(step) * 0.1, 0.2), false);
        }
        let line = told(hand.release(&picture, false));
        assert_eq!(line, [(2., 0.), (7., 0.2), (10., 0.2)]);
    }

    #[test]
    fn outside_the_mix_and_a_press_without_a_move_do_nothing() {
        let picture = picture();
        let (hand, on) = (Hand::default(), sheet(&picture));
        hand.press(on, spot(&picture, -3., 0.5), false, false);
        assert_eq!(hand.release(&picture, false), None);
        hand.press(on, spot(&picture, 8., 1.), false, false);
        assert_eq!(hand.release(&picture, false), None);
        let deleted = Stroke::Delete {
            outgoing: false,
            index: 1,
        };
        let second = hand.press(on, spot(&picture, 8., 1.), false, true);
        assert_eq!(second, Some(deleted));
    }

    #[test]
    fn a_line_holds_only_so_many_points() {
        let mut picture = picture();
        picture.lines[0].points = (0..128)
            .map(|at| Point {
                sec: f64::from(at) * 0.05,
                height: 0.,
            })
            .collect();
        let (hand, on) = (Hand::default(), sheet(&picture));
        hand.press(on, spot(&picture, 12., 0.8), false, false);
        assert_eq!(hand.release(&picture, false), Some(Stroke::Full));
        assert_eq!(hand.points(&picture, "gain", false).len(), 128);
    }

    #[test]
    fn a_drawn_curve_is_the_shown_one() {
        assert_eq!(shown_curve("gain"), "volume");
        assert_eq!(shown_curve("noise"), "noise");
    }
}
