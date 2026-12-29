/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{
    answered, controls,
    files::{self, MixFiles},
    names, words,
};
use crate::{
    api::fork::mix::{self as api, Change, Draw, Move, Pair, Step},
    artwork::Picture as Cover,
    components::{
        dialog::{AlertDialog, DialogAction},
        fork::{
            mix::{HEIGHT, Inks, MixCanvas, Pull, Stroke},
            mix_parts::{Choice, Choose, Face, MixDialog, SlidingBar, SongRow, mark, progress_bar},
        },
        icon_button::IconButton,
        text::Text,
        window_bar::named,
    },
    icons::Icon,
    models::fork::mix::{Picture, Queue, Refusal, Song, Stage, Transition},
    t,
    theme::{Theme, typography::Role},
    ui::{
        fork::on_change,
        player::{self, state::Tick},
        session,
    },
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::{
    rc::Rc,
    time::{Duration, Instant},
};

/// How long before the mix the button on the window belongs to the player.
const NEAR: f64 = 25.;
const SAID_FOR: Duration = Duration::from_secs(6);

/// The mix between two songs of the queue: to look at, to change and to listen to.
pub(super) struct TransitionSheet {
    open: bool,
    view: Entity<Overview>,
}

impl TransitionSheet {
    pub(super) fn new(files: &Entity<MixFiles>, cx: &mut Context<Self>) -> Self {
        let view = cx.new(|cx| Overview::new(files.clone(), cx));
        // The question before drawings go stands over the card, which this draws.
        cx.observe(&view, |_, _, cx| cx.notify()).detach();
        Self { open: false, view }
    }

    #[cfg(feature = "capture")]
    pub(super) fn renders(&self, cx: &App) -> usize {
        self.view.read(cx).render_count
    }

    pub(super) fn show(&mut self, cx: &mut Context<Self>) {
        self.open = true;
        self.view.update(cx, Overview::opened);
        cx.notify();
    }

    fn close(&mut self, cx: &mut Context<Self>) {
        self.open = false;
        self.view.update(cx, Overview::closed);
        cx.notify();
    }
}

impl Render for TransitionSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let (view, sheet) = (self.view.clone(), cx.weak_entity());
        let asked = self.view.read(cx).asked.clone();
        let several = asked.as_ref().is_some_and(|(_, several)| *several);
        let (keep, go, back) = (self.view.clone(), self.view.clone(), self.view.clone());
        let keep = move |_: &mut Window, cx: &mut App| {
            keep.update(cx, |view, cx| {
                view.asked = None;
                cx.notify();
            });
        };
        div()
            .child(
                MixDialog::new(
                    "transition-sheet",
                    t!(transition_open),
                    self.open,
                    move |_, cx| {
                        let _ = sheet.update(cx, Self::close);
                    },
                    move || view.clone(),
                )
                .on_undo(move |_, cx| {
                    back.update(cx, |view, cx| {
                        if view.can_undo() {
                            view.draw(Draw::Undo, cx);
                        }
                    });
                }),
            )
            .child(
                AlertDialog::new(
                    "transition-replace",
                    if several {
                        t!(automix_ov_replace_many)
                    } else {
                        t!(automix_ov_replace)
                    },
                )
                .open(asked.is_some())
                .text(t!(automix_ov_replace_text))
                .action(DialogAction::new(t!(cancel), keep.clone()))
                .action(DialogAction::new(t!(mix_files_replace), move |_, cx| {
                    go.update(cx, |view, cx| {
                        if let Some((change, _)) = view.asked.take() {
                            view.change(change, cx);
                        }
                    });
                }))
                .on_dismiss(keep),
            )
    }
}

/// All that the overview shows of the player's place in the song.
#[derive(Default, PartialEq)]
struct Timed {
    /// Only while it is on the picture.
    head: Option<f64>,
    clock: Option<String>,
    is_near: bool,
    is_heard: bool,
}

pub(super) struct Overview {
    open: bool,
    /// How far on from the pair that is shown the next answer is to be.
    by: isize,
    /// None until the server has answered, and Some(None) when nothing plays.
    shown: Option<Option<Transition>>,
    pub(super) picture: Option<Rc<Picture>>,
    /// How far the mix that is heard was, and when that was told. The song's own second can't tell: a loop goes back.
    heard: Option<(f64, Instant)>,
    /// Something was done to the picture, so the next one starts anew even if it is the same.
    stale: bool,
    /// The playing song is about to go to shortly before its mix.
    hearing: bool,
    /// Where the preview is, in seconds from the mix's start; Some(None) while it is being prepared.
    preview: Option<Option<f64>>,
    pull: Option<Pull>,
    /// The curve that is drawn.
    pub(super) line: Option<&'static str>,
    pub(super) customize: bool,
    /// Where the part to repeat starts and how long it is.
    pub(super) repeat: (f64, f64),
    said: Option<SharedString>,
    /// The songs were moved by 10 ms last, which only shows to the millisecond.
    nudged: bool,
    /// There was something to tell of the analysis, so its row keeps its room.
    has_told: bool,
    /// What became of the queue's order.
    pub(super) ordered: Option<SharedString>,
    pub(super) files: Entity<MixFiles>,
    /// What waits for a yes, because it replaces a drawing, and whether it is more than one.
    asked: Option<(Change, bool)>,
    pub(super) queue: Queue,
    pub(super) sorting: bool,
    reading: Task<()>,
    asking: Task<()>,
    playing: Task<()>,
    saying: Task<()>,
    /// The song that plays, and whether it is being mixed, when that was last looked at.
    seen: (Option<String>, bool),
    timed: Timed,
    /// Follow the playhead and the player while the overview is open.
    following: Option<[Subscription; 2]>,
    #[cfg(feature = "capture")]
    render_count: usize,
}

impl Overview {
    fn new(files: Entity<MixFiles>, cx: &mut Context<Self>) -> Self {
        on_change("mix", cx, Self::read);
        cx.observe(&files, |_, _, cx| cx.notify()).detach();
        Self {
            open: false,
            by: 0,
            shown: None,
            picture: None,
            heard: None,
            stale: false,
            hearing: false,
            preview: None,
            pull: None,
            line: None,
            customize: false,
            repeat: (0., 2.),
            said: None,
            nudged: false,
            has_told: false,
            ordered: None,
            files,
            asked: None,
            queue: Queue::default(),
            sorting: false,
            reading: Task::ready(()),
            asking: Task::ready(()),
            playing: Task::ready(()),
            saying: Task::ready(()),
            seen: (None, false),
            timed: Timed::default(),
            following: None,
            #[cfg(feature = "capture")]
            render_count: 0,
        }
    }

    fn opened(&mut self, cx: &mut Context<Self>) {
        self.open = true;
        self.by = 0;
        self.shown = None;
        self.picture = None;
        self.line = None;
        self.said = None;
        self.nudged = false;
        self.has_told = false;
        self.ordered = None;
        self.files.update(cx, |files, _| files.said = None);
        self.seen = Self::plays(cx);
        self.timed = Timed::default();
        let now = player::state(cx);
        let mixes = cx.observe(&now, |this, _, cx| {
            let plays = Self::plays(cx);
            if this.seen != plays {
                this.seen = plays;
                this.read(cx);
            }
            cx.notify();
        });
        // The player tells its place twenty times a second, and most of that shows nowhere.
        let time = cx.subscribe(&now, |this, _, _: &Tick, cx| {
            let timed = this.timed(cx);
            if this.timed != timed {
                this.timed = timed;
                cx.notify();
            }
        });
        self.following = Some([time, mixes]);
        Self::tell(true, cx);
        self.read(cx);
        cx.notify();
    }

    fn plays(cx: &App) -> (Option<String>, bool) {
        let now = player::state(cx);
        let now = &now.read(cx).player;
        (now.video_id.clone(), now.is_crossfading)
    }

    /// What only the overview needs comes and goes with it.
    fn tell(open: bool, cx: &mut Context<Self>) {
        if let Some(client) = session::client(cx) {
            let request = api::shown(&client, open);
            cx.spawn(async move |_, _| {
                let _ = request.await;
            })
            .detach();
        }
    }

    fn closed(&mut self, cx: &mut Context<Self>) {
        self.open = false;
        Self::tell(false, cx);
        self.following = None;
        self.asked = None;
        self.stop(cx);
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        if !self.open {
            return;
        }
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::transition(&client, self.pair().as_ref(), self.steps(), self.by);
        self.reading = cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| {
                match answer {
                    Ok(upcoming) => this.show(upcoming.transition),
                    Err(error) => {
                        this.by = 0;
                        this.put_back(cx);
                        session::fail(error, cx);
                    }
                }
                cx.notify();
            });
        });
        let request = api::queue(&client);
        self.asking = cx.spawn(async move |this, cx| {
            let Ok(queue) = request.await else { return };
            let _ = this.update(cx, |this, cx| {
                this.queue = queue;
                cx.notify();
            });
        });
    }

    fn show(&mut self, mut transition: Option<Transition>) {
        self.by = 0;
        let before = self.pair();
        let picture = transition.as_mut().and_then(|it| it.picture.take());
        let is_other = before != transition.as_ref().and_then(Pair::of);
        // The same picture again would end a drag that goes on, which another pair must.
        if self.stale || is_other || self.picture.as_deref() != picture.as_ref() {
            self.picture = picture.map(Rc::new);
            self.pull = None;
            self.stale = false;
        }
        self.has_told = !is_other && self.has_told;
        self.has_told |= transition.as_ref().is_some_and(|it| it.progress.is_some());
        self.heard = transition
            .as_ref()
            .and_then(|it| it.heard_sec)
            .map(|sec| (sec, Instant::now()));
        self.shown = Some(transition);
        if is_other {
            // What was said and done was about two other songs.
            self.line = None;
            self.said = None;
            self.nudged = false;
            self.asked = None;
        } else if let Some(picture) = &self.picture {
            let drawn = |line: &&str| picture.lines.iter().any(|drawn| drawn.curve == **line);
            self.line = self.line.filter(drawn);
        }
    }

    /// What was moved by hand goes back to where the last answer has it.
    fn put_back(&mut self, cx: &mut Context<Self>) {
        self.picture = self.picture.take().map(|it| Rc::new((*it).clone()));
        self.pull = None;
        cx.notify();
    }

    pub(super) fn pair(&self) -> Option<Pair> {
        Pair::of(self.shown.as_ref()?.as_ref()?)
    }

    /// The pair by name, for what is typed or chosen for it alone.
    pub(super) fn pair_name(&self) -> String {
        self.pair()
            .map(|of| format!("{} {}", of.from, of.to))
            .unwrap_or_default()
    }

    pub(super) fn say(&mut self, what: impl Into<SharedString>, cx: &mut Context<Self>) {
        self.said = Some(what.into());
        self.saying = cx.spawn(async move |this, cx| {
            cx.background_executor().timer(SAID_FOR).await;
            let _ = this.update(cx, |this, cx| {
                this.said = None;
                cx.notify();
            });
        });
        cx.notify();
    }

    fn step(&mut self, by: isize, cx: &mut Context<Self>) {
        self.stop(cx);
        self.by += by;
        self.read(cx);
    }

    /// How many pairs lie before the one that is shown.
    fn steps(&self) -> usize {
        self.shown.iter().flatten().next().map_or(0, |it| it.steps)
    }

    /// `change`, after a question where it would replace what was drawn by hand.
    pub(super) fn ask(&mut self, change: Change, cx: &mut Context<Self>) {
        let drawn = |lane: Option<&str>| {
            let lines = self.picture.iter().flat_map(|it| &it.lines);
            let mut lanes: Vec<_> = lines
                .filter(|line| line.by_hand && lane.is_none_or(|lane| lane == line.lane))
                .map(|line| &line.lane)
                .collect();
            lanes.dedup();
            lanes.len()
        };
        let build_up = self.picture.as_ref().is_some_and(|it| it.has_build_up);
        let replaced = match &change {
            Change::Preset(name) if name != "custom" => drawn(None),
            Change::Shape(lane, _) => drawn(Some(lane)),
            Change::Bars(_) | Change::BeatMatch(_) | Change::Unplace if build_up => drawn(None),
            _ => 0,
        };
        if replaced > 0 {
            self.asked = Some((change, replaced > 1));
            cx.notify();
        } else {
            self.change(change, cx);
        }
    }

    pub(super) fn change(&mut self, change: Change, cx: &mut Context<Self>) {
        self.stop(cx);
        self.nudged = false;
        let Some((client, pair)) = session::client(cx).zip(self.pair()) else {
            return;
        };
        let request = api::change(&client, &pair, change);
        self.after(request, cx, |_, (), _| {});
    }

    pub(super) fn draw(&mut self, step: Draw, cx: &mut Context<Self>) {
        self.draw_on(self.line, step, cx);
    }

    /// Makes a lane's curves points and takes up the first of them. The server turns a loop mix into one that can be drawn.
    pub(super) fn start(
        &mut self,
        lane: &str,
        curve: Option<&'static str>,
        cx: &mut Context<Self>,
    ) {
        self.draw_on(curve, Draw::Start(lane.to_owned()), cx);
    }

    fn draw_on(&mut self, line: Option<&'static str>, step: Draw, cx: &mut Context<Self>) {
        self.stop(cx);
        self.nudged = false;
        let Some((client, pair)) = session::client(cx).zip(self.pair()) else {
            return;
        };
        let request = api::draw(&client, &pair, step);
        self.after(request, cx, move |this, answer, cx| match answer.refused {
            Some(why) => this.say(words::refusal(why), cx),
            None if this.pair().as_ref() == Some(&pair) => this.line = line,
            None => {}
        });
    }

    pub(super) fn can_undo(&self) -> bool {
        self.shown.iter().flatten().any(|it| it.can_undo)
    }

    pub(super) fn is_edited(&self) -> bool {
        self.shown.iter().flatten().any(|it| it.is_edited)
    }

    pub(super) fn move_song(&mut self, to: Move, cx: &mut Context<Self>) {
        self.stop(cx);
        let Some((client, pair)) = session::client(cx).zip(self.pair()) else {
            return;
        };
        let request = api::move_song(&client, &pair, to);
        self.nudged = false;
        self.after(request, cx, move |this, answer, cx| match answer.held {
            Some(why) => this.say(words::held(why), cx),
            None => {
                this.said = None;
                this.nudged = to.step == Step::Nudge && this.pair().as_ref() == Some(&pair);
            }
        });
    }

    /// Waits for what was asked for, then reads what has become of the mix.
    fn after<T: 'static>(
        &mut self,
        request: crate::api::Request<T>,
        cx: &mut Context<Self>,
        done: impl FnOnce(&mut Self, T, &mut Context<Self>) + 'static,
    ) {
        cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| match answer {
                Ok(answer) => {
                    done(this, answer, cx);
                    this.stale = true;
                    this.read(cx);
                }
                Err(error) => {
                    this.put_back(cx);
                    session::fail(error, cx);
                }
            });
        })
        .detach();
    }

    pub(super) fn sort(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.sorting = true;
        self.ordered = None;
        cx.notify();
        let request = api::best(&client);
        cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| {
                this.sorting = false;
                match answer {
                    Ok(answer) => {
                        this.ordered = Some(words::sorted(&answer).into());
                        this.read(cx);
                    }
                    Err(error) => session::fail(error, cx),
                }
                cx.notify();
            });
        })
        .detach();
    }

    pub(super) fn analyse(&mut self, on: bool, cx: &mut Context<Self>) {
        if let Some(client) = session::client(cx) {
            self.after(api::analyse_queue(&client, on), cx, |_, (), _| {});
        }
    }

    /// The player itself goes to shortly before the mix, which is ready by then.
    fn hear(&mut self, cx: &mut Context<Self>) {
        let Some((client, pair)) = session::client(cx).zip(self.pair()) else {
            return;
        };
        self.hearing = true;
        let request = api::hear(&client, &pair);
        self.playing = cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| {
                this.hearing = false;
                match answer {
                    Ok(answer) if !answer.done => {
                        session::toast(t!(transition_preview_failed), cx);
                    }
                    Ok(_) => {}
                    Err(error) => session::fail(error, cx),
                }
                cx.notify();
            });
        });
        cx.notify();
    }

    /// The app's own playback waits while the preview plays; the server sees to that.
    fn play(&mut self, cx: &mut Context<Self>) {
        let Some((client, pair)) = session::client(cx).zip(self.pair()) else {
            return;
        };
        let lines = api::preview(&client, &pair);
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
        self.hearing = false;
        self.playing = Task::ready(());
        cx.notify();
    }

    /// Where the player is, in seconds from the mix's start; None when it plays neither song.
    fn at(&self, cx: &App) -> Option<f64> {
        let (pair, picture) = (self.shown.as_ref()?.as_ref()?, self.picture.as_ref()?);
        let now = player::state(cx);
        let now = now.read(cx);
        let playing = now.player.video_id.as_deref()?;
        let second = now.timeline.position_ms as f64 / 1000.;
        if pair.steps > 0 || picture.is_passed {
            None
        } else if playing == pair.from.id {
            Some((second - picture.from_sec) / picture.from.rate)
        } else if pair.is_heard && playing == pair.to.as_ref()?.id {
            Some(match self.heard {
                Some((sec, told)) => sec + told.elapsed().as_secs_f64(),
                None => (second - picture.to_sec) / picture.to.rate,
            })
        } else {
            None
        }
    }

    /// Whether the button on the window is the player's. The tempo may begin to change before the mix starts, and that is
    /// heard.
    fn is_near(&self, at: Option<f64>) -> bool {
        let ramp = self.picture.as_ref().map_or(0., |picture| {
            (picture.from_sec - picture.heard_from) / picture.from.rate
        });
        at.is_some_and(|at| at + ramp > -NEAR)
    }

    fn timed(&self, cx: &App) -> Timed {
        let at = self.at(cx);
        let picture = self.picture.as_ref();
        Timed {
            head: picture.and_then(|it| at.filter(|at| (it.start..=it.end).contains(at))),
            clock: picture.and_then(|it| words::clock(at, it, false)),
            is_near: self.is_near(at),
            is_heard: self.is_heard(cx),
        }
    }

    fn head(&self, sub: String, cx: &mut Context<Self>) -> Div {
        let rtl = LayoutDirection::global(cx).is_rtl();
        let quiet = Theme::current(cx).scheme.on_surface_variant;
        let last = self.shown.iter().flatten().all(|it| it.is_last);
        let button = |id: &'static str, icon: Icon, label: &'static str, off: bool| {
            IconButton::new(id, icon, label)
                .size(32.)
                .icon_size(20.)
                .dense()
                .disabled(off)
        };
        div()
            .w_full()
            .mb(px(14.))
            .flex()
            .items_start()
            .gap(px(4.))
            .when(rtl, |row| row.flex_row_reverse())
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(
                        Text::new(t!(transition_title))
                            .size(18.)
                            .line_height(24.)
                            .bold(),
                    )
                    .child(
                        Text::new(sub)
                            .role(Role::BodySmall)
                            .size(13.)
                            .line_height(18.)
                            .color(quiet),
                    ),
            )
            .child(named(
                "transition-previous-name",
                t!(transition_previous_pair),
                button(
                    "transition-previous",
                    Icon::KeyboardArrowLeft,
                    t!(transition_previous_pair),
                    self.steps() == 0,
                )
                .on_click(cx.listener(|this, _, _, cx| this.step(-1, cx))),
            ))
            .child(named(
                "transition-next-name",
                t!(transition_next_pair),
                button(
                    "transition-next",
                    Icon::KeyboardArrowRight,
                    t!(transition_next_pair),
                    last,
                )
                .on_click(cx.listener(|this, _, _, cx| this.step(1, cx))),
            ))
            .child(
                button("transition-close", Icon::Close, t!(automix_ov_close), false).on_click(
                    |_, _, cx| {
                        let sheet = super::mix(cx).transitions.clone();
                        sheet.update(cx, TransitionSheet::close);
                    },
                ),
            )
    }

    fn song(id: &'static str, song: Option<&Song>, cx: &App) -> SongRow {
        let url = song.and_then(|song| song.artwork.clone());
        let cover = url.map_or(Cover::None, |url| {
            Cover::Remote(session::artwork(cx), url.into())
        });
        let color = Inks::current(cx).songs[usize::from(id != "mix-from")];
        SongRow::new(
            id,
            song.cloned(),
            cover,
            color,
            t!(automix_ov_nothing_queued),
        )
    }

    pub(super) fn is_heard(&self, cx: &App) -> bool {
        let long = self.picture.as_ref().map_or(0., |it| it.seconds);
        self.shown.iter().flatten().any(|it| it.is_heard)
            || self.at(cx).is_some_and(|at| (0. ..=long).contains(&at))
    }

    fn canvas(&self, picture: &Rc<Picture>, at: Option<f64>, cx: &mut Context<Self>) -> MixCanvas {
        let canvas = MixCanvas::new(picture.clone())
            .at(at.filter(|at| (picture.start..=picture.end).contains(at)));
        let this = cx.weak_entity();
        let of = self.pair();
        let Some(line) = self
            .line
            .filter(|_| picture.kind != "loop" && picture.is_analysed)
        else {
            if words::window_off(picture, self.is_heard(cx)).is_some() {
                return canvas;
            }
            return canvas.on_pull(move |pull, done, _, cx| {
                let _ = this.update(cx, |this, cx| {
                    this.pull = pull.filter(|_| this.pair() == of);
                    if let Some(pull) = this.pull.filter(|_| done) {
                        let to = Move {
                            outgoing: pull.outgoing,
                            by: pull.by,
                            step: if pull.free { Step::Free } else { Step::Beats },
                        };
                        this.move_song(to, cx);
                    }
                    cx.notify();
                });
            });
        };
        canvas.draw(line, move |stroke, _, cx| {
            let curve = line.to_owned();
            let _ = this.update(cx, |this, cx| {
                if this.pair() != of {
                    return;
                }
                let step = match stroke {
                    Stroke::Line { outgoing, points } => Draw::Line {
                        curve,
                        outgoing,
                        points,
                    },
                    Stroke::Delete { outgoing, index } => Draw::Delete {
                        curve,
                        outgoing,
                        index,
                    },
                    Stroke::Full => {
                        this.say(words::refusal(Refusal::TooManyPoints), cx);
                        return;
                    }
                };
                this.draw(step, cx);
            });
        })
    }

    /// On the window: the player's own button while the mix is near or heard, else the mix alone.
    fn button(&self, heard: Option<f64>, cx: &mut Context<Self>) -> Stateful<Div> {
        let near = self.is_near(heard) && self.preview.is_none();
        let playing = player::state(cx).read(cx).player.is_playing;
        let first = self.steps() == 0;
        let off = !near
            && self
                .picture
                .as_ref()
                .is_none_or(|it| !it.is_analysed || it.preset == "none" || (first && it.is_passed));
        let (icon, label) = match (near, self.preview) {
            (true, _) if playing => (Icon::Stop, t!(automix_ov_pause)),
            (true, _) => (Icon::PlayArrow, t!(automix_ov_play)),
            (_, None) if self.hearing => (Icon::PlayArrow, t!(transition_preview_preparing)),
            (_, None) => (Icon::PlayArrow, t!(transition_preview)),
            (_, Some(None)) => (Icon::Stop, t!(transition_preview_preparing)),
            (_, Some(Some(_))) => (Icon::Stop, t!(transition_preview_stop)),
        };
        named(
            "transition-preview-name",
            label,
            controls::play_button(icon, label, off, cx).on_click(cx.listener(
                move |this, _, _, cx| {
                    if off || this.hearing {
                        return;
                    }
                    if near {
                        player::state(cx).read(cx).send("play-pause", cx);
                    } else if this.preview.is_some() {
                        this.stop(cx);
                    } else if first {
                        this.hear(cx);
                    } else {
                        this.play(cx);
                    }
                },
            )),
        )
    }

    fn pill(&self, picture: &Picture, cx: &mut Context<Self>) -> Choose {
        let is_loop = picture.preset == "loop" || picture.kind == "loop";
        let choices = picture
            .lengths
            .iter()
            .map(|&bars| Choice {
                name: if bars == 0 {
                    t!(transition_length_auto).into()
                } else {
                    t!(transition_bars, bars).into()
                },
                picked: bars == picture.length,
                disabled: is_loop && bars != 0,
            })
            .collect();
        let (lengths, this) = (picture.lengths.clone(), cx.weak_entity());
        let label = if is_loop {
            t!(automix_ov_loop_length)
        } else {
            t!(transition_length)
        };
        Choose::new(
            "transition-length",
            label,
            words::length(picture),
            Face::Pill,
            choices,
            move |index, _, cx| {
                let change = Change::Bars(lengths[index]);
                let _ = this.update(cx, |this, cx| this.ask(change, cx));
            },
        )
        .of(self.pair_name())
        .disabled(picture.preset == "none")
    }

    fn well(&self, picture: &Rc<Picture>, heard: Option<f64>, cx: &mut Context<Self>) -> Div {
        let at = self.preview.unwrap_or(heard);
        let middle = (picture.seconds / 2. - picture.start) / (picture.end - picture.start);
        // Centred on the window, whatever their own width.
        let over = |top: f32, el: AnyElement| {
            div()
                .absolute()
                .top(px(top))
                .left(relative(middle as f32 - 0.5))
                .w_full()
                .flex()
                .justify_center()
                .child(el)
        };
        div()
            .relative()
            .w_full()
            .pb(px(16.))
            .child(self.canvas(picture, at, cx))
            .child(over(
                HEIGHT / 2. - 15.,
                self.button(heard, cx).into_any_element(),
            ))
            .child(over(
                HEIGHT - 14.,
                self.pill(picture, cx).into_any_element(),
            ))
    }

    fn legend(&self, clock: Option<String>, cx: &App) -> Div {
        let (inks, rtl) = (Inks::current(cx), LayoutDirection::global(cx).is_rtl());
        let quiet = Theme::current(cx).scheme.on_surface_variant;
        let small = |text: SharedString| Text::new(text).size(11.).line_height(16.).color(quiet);
        let key = |mark: Div, name: &str| {
            div()
                .flex()
                .items_center()
                .gap(px(5.))
                .when(rtl, |row| row.flex_row_reverse())
                .child(mark)
                .child(small(name.to_owned().into()))
        };
        div()
            .w_full()
            .mt(px(8.))
            .mb(px(14.))
            .px(px(2.))
            .flex()
            .flex_wrap()
            .items_center()
            .gap_x(px(12.))
            .gap_y(px(4.))
            .when(rtl, |row| row.flex_row_reverse())
            .child(key(mark(inks.low, false), t!(automix_ov_low)))
            .child(key(mark(inks.mid_edge, false), t!(automix_ov_mid)))
            .child(key(mark(inks.high, false), t!(automix_ov_high)))
            .children(["volume", "eq", "effect", "fx"].map(|lane| {
                key(
                    crate::components::fork::mix_parts::lane_mark(lane, cx),
                    names::lane(lane),
                )
            }))
            .child(div().flex_1())
            .children(clock.map(|clock| small(clock.into())))
    }

    /// What is being done for the mix. The row keeps its room, so what is under it doesn't jump; a mix that is heard needs
    /// none of it.
    fn progress(&self, pair: &Transition, cx: &App) -> Option<Div> {
        let scheme = Theme::current(cx).scheme;
        let row = |said: String, ink: Hsla, bar: Option<AnyElement>| {
            div()
                .w_full()
                .min_h(px(26.))
                .mt(px(8.))
                .px(px(2.))
                .flex()
                .flex_col()
                .gap(px(4.))
                .child(Text::new(said).size(12.).line_height(16.).color(ink))
                .children(bar)
        };
        let quiet = scheme.on_surface_variant;
        let empty = || {
            self.has_told
                .then(|| row(String::new(), quiet, None).invisible())
        };
        if self.is_heard(cx) {
            return empty();
        }
        if let Some(of) = &pair.progress {
            let (said, done) = words::progress(of);
            let ink = if of.stage == Stage::Failed {
                scheme.error
            } else {
                quiet
            };
            let bar = done.map(|done| progress_bar(done, cx).into_any_element());
            return Some(row(said, ink, bar));
        }
        let now = player::state(cx);
        let copy = now.read(cx).player.addon.as_ref();
        let coming = copy.filter(|it| it.video_id == pair.from.id);
        let coming = coming.and_then(|it| it.coming).map(words::copy);
        let (said, goes_on) = if self.preview == Some(None) || self.hearing {
            (t!(transition_preview_preparing).to_owned(), true)
        } else if let Some(coming) = coming {
            coming
        } else {
            return empty();
        };
        let bar = goes_on.then(|| SlidingBar.into_any_element());
        Some(row(said, quiet, bar))
    }

    /// Why there is no picture of the mix.
    fn nothing(&self) -> String {
        let fault = self.shown.iter().flatten().find_map(|it| it.fault.as_ref());
        if let Some(fault) = fault {
            return t!(automix_ov_fault, fault);
        }
        let said = match &self.shown {
            None => t!(automix_ov_planning),
            Some(None) => t!(automix_ov_nothing_plays),
            Some(Some(pair)) if pair.to.is_none() => t!(automix_ov_nothing_next),
            Some(Some(pair)) => match pair.progress.as_ref().map(|it| it.stage) {
                Some(Stage::Failed | Stage::TooLong) => t!(automix_ov_plain),
                Some(_) => t!(automix_ov_planned_later),
                None => t!(automix_ov_planning),
            },
        };
        said.to_owned()
    }

    /// The one line under the controls.
    pub(super) fn note(&self, cx: &App) -> Option<SharedString> {
        let unsaved = self.shown.iter().flatten().find_map(|it| it.unsaved);
        let unsaved = unsaved.map(|why| SharedString::from(words::unsaved(why)));
        let Some(picture) = &self.picture else {
            return self.said.clone().or(unsaved);
        };
        if let Some(pull) = self.pull {
            return Some(words::places(picture, Some(pull), false).into());
        }
        if self.said.is_some() {
            return self.said.clone();
        }
        if unsaved.is_some() {
            return unsaved;
        }
        Some(if self.nudged {
            words::nudged(picture).into()
        } else {
            words::note(picture, self.is_edited(), self.is_heard(cx)).into()
        })
    }

    pub(super) fn restore(&mut self, cx: &mut Context<Self>) {
        self.ordered = None;
        if let Some(client) = session::client(cx) {
            let this = cx.weak_entity();
            answered(api::restore_order(&client), cx, move |answer, cx| {
                let _ = this.update(cx, |this, cx| {
                    let said = if answer.done {
                        t!(automix_ov_restored)
                    } else {
                        t!(automix_ov_sort_mixing)
                    };
                    this.ordered = Some(said.into());
                    cx.notify();
                });
            });
        }
    }

    pub(super) fn export(&self, cx: &mut App) {
        let shown = self.shown.iter().flatten().next();
        if let Some((pair, shown)) = self.pair().zip(shown) {
            let next = shown.to.as_ref().map_or("", |it| &it.title);
            files::export_pair(pair, [&shown.from.title, next], cx);
        }
    }

    pub(super) fn analysis(&self) -> Option<crate::models::fork::mix::Analysis> {
        self.shown.as_ref()?.as_ref()?.queue
    }
}

impl Render for Overview {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        #[cfg(feature = "capture")]
        {
            self.render_count += 1;
        }
        let heard = self.at(cx);
        let picture = self.picture.clone();
        let sub = picture
            .as_ref()
            .map_or_else(|| self.nothing(), |it| words::headline(it));
        let card = div().w_full().child(self.head(sub, cx));
        let card = match &self.shown {
            Some(Some(pair)) => {
                let well = match &picture {
                    Some(picture) => self.well(picture, heard, cx),
                    None => controls::message(self.nothing(), cx),
                };
                let paused = !player::state(cx).read(cx).player.is_playing;
                let clock = picture.as_ref().and_then(|picture| match self.preview {
                    Some(at) => words::clock(at, picture, false),
                    None => words::clock(heard, picture, paused),
                });
                card.child(
                    div()
                        .mb(px(8.))
                        .child(Self::song("mix-from", Some(&pair.from), cx)),
                )
                .child(well)
                .child(
                    div()
                        .mt(px(8.))
                        .child(Self::song("mix-to", pair.to.as_ref(), cx)),
                )
                .children(self.progress(pair, cx))
                .child(self.legend(clock, cx))
            }
            _ => card.child(controls::message(self.nothing(), cx)),
        };
        card.child(self.controls(cx))
    }
}
