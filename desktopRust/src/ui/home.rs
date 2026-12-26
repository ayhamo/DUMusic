/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */

mod explore;
mod launch;
pub(crate) mod links;
pub(super) mod promo;
mod shelves;

use super::fork::own_library::{HomeParts, home_state}; // fork
use super::nav::{self, Route};
use crate::{
    api::{Client, Page, ServerExit},
    artwork::Artwork,
    components::{
        Anchor,
        button::Button,
        chip::{Chip, ExpandableChip},
        home_header::{AccountButton, AccountGreeting, Avatar},
        kept::{Keep, Stood, kept},
        menu::{Menu, MenuItem},
        scrollbar::Scrollbar,
        states::{EndOfPage, LoadingIndicator, OfflineErrorState, ServerStopped},
        strip::{Strip, StripScroll},
        tip::Tipped,
        window_bar::ROUND,
    },
    effects,
    i18n::{self, Key, keys},
    icons::Icon,
    models::home::{Blocked, HomePage},
    t,
    theme::{Theme, metrics::MINI_PLAYER_CLEARANCE, motion::Motion},
};
use explore::Explore;
use gpui_kit::{
    base::{LayoutDirection, TestSupportExt as _},
    prelude::*,
    *,
};
use launch::Launch;
pub(crate) use shelves::card_kind;
use shelves::{ShelfRow, shelf};
use std::{rc::Rc, time::Instant};

const MOODS: [(Key, &str); 10] = [
    (
        keys::relax,
        "ggM8SgQIBxADSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::sleep,
        "ggM8SgQIBxABSgQIBRADSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::energize,
        "ggM8SgQIBxABSgQIBRABSgQICRADSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::sad,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChADSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::romance,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRADSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::feel_good,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBADSgQIBBABSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::workout,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBADSgQIDhABSgQIAxABSgQIBhAB",
    ),
    (
        keys::party,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhADSgQIAxABSgQIBhAB",
    ),
    (
        keys::commute,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxADSgQIBhAB",
    ),
    (
        keys::focus,
        "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAD",
    ),
];

const HEADER: f32 = 56.; // HomeScreen.kt:1132
/// What the list holds under its shelves: the moods with the chart, and the end of the page.
const BELOW: usize = 2;

pub struct Home {
    pub client: Option<Client>,
    pub scroll: ListState,
    stood: Stood,
    /// On its way up to the start: from how far down, and since when.
    rising: Option<(f32, Instant)>,
    artwork: Entity<Artwork>,
    explore: Entity<Explore>,
    above: Entity<HomeParts>, // fork
    below: Entity<HomeParts>, // fork
    launch: Entity<Launch>,
    rows: Rc<Vec<Rc<ShelfRow>>>,
    account: Option<String>,
    avatar: Option<String>,
    background: Option<String>,
    continuation: Option<String>,
    pub mood: Option<usize>,
    mood_open: bool,
    request_task: Option<Task<()>>,
    loading: Option<Page>,
    failure: Option<Page>,
    // fork
    /// What was on screen before Home was asked again, for when that fails.
    kept: Option<Kept>,
    /// The last try to load the first page failed.
    unloaded: bool,
    retrying: Option<Task<()>>,
    // end fork
    stopped: Option<ServerExit>,
    releases: bool,
    downloaded_only: bool,
    turning_off: bool,
    chips: StripScroll,
    account_open: bool,
    account_anchor: Anchor,
    measure: Anchor,
    #[cfg(feature = "capture")]
    pub render_count: usize,
}

// fork
struct Kept {
    rows: Rc<Vec<Rc<ShelfRow>>>,
    background: Option<String>,
    continuation: Option<String>,
    releases: bool,
    top: ListOffset,
}

/// A failed load keeps what is on screen for the same account and mood, and is tried again a few times.
/// The idea is Metrolist's (GPL-3.0, 21bae2d45).
impl Home {
    fn account_changed(&mut self, cx: &mut Context<Self>) {
        self.kept = None;
        self.rows = Rc::default();
        self.select(self.mood, cx);
    }

    fn keep(&mut self, mood: Option<usize>) {
        if mood != self.mood {
            self.kept = None;
        } else if !self.rows.is_empty() {
            self.kept = Some(Kept {
                rows: self.rows.clone(),
                background: self.background.clone(),
                continuation: self.continuation.clone(),
                releases: self.releases,
                top: self.scroll.logical_scroll_top(),
            });
        }
    }

    /// Whether what was on screen before is there again.
    fn bring_back(&mut self) -> bool {
        let Some(kept) = self.kept.take() else {
            return false;
        };
        self.scroll.reset(kept.rows.len() + BELOW);
        self.scroll.scroll_to(kept.top);
        self.rows = kept.rows;
        self.background = kept.background;
        self.continuation = kept.continuation;
        self.releases = kept.releases;
        true
    }

    /// Back in the app: loads again if the last load failed, and leaves the screen as it is until that is done.
    pub(super) fn returned(&mut self, cx: &mut Context<Self>) {
        if self.unloaded && self.loading != Some(Page::First) {
            self.try_again(true, cx);
        }
    }

    fn try_again(&mut self, at_once: bool, cx: &mut Context<Self>) {
        let Some(client) = self.client.clone() else {
            return;
        };
        let params = self.mood.map(|mood| MOODS[mood].1.to_owned());
        self.retrying = Some(cx.spawn(async move |home, cx| {
            let pauses = crate::api::fork::queue::home_pauses(&client).await;
            let first = at_once.then_some(0);
            for pause in first.into_iter().chain(pauses.unwrap_or_default()) {
                let pause = std::time::Duration::from_millis(pause);
                cx.background_executor().timer(pause).await;
                let Ok(page) = client.home(Page::First, params.clone()).await else {
                    continue;
                };
                if !page.shelves.is_empty() {
                    let _ = home.update(cx, |home, cx| home.replace(page, cx));
                    return;
                }
            }
        }));
    }

    fn replace(&mut self, page: HomePage, cx: &mut Context<Self>) {
        if self.stopped.is_some() || self.downloaded_only {
            return;
        }
        let top = self.scroll.logical_scroll_top();
        self.request_task = None;
        self.failure = None;
        self.releases = false;
        self.rows = Rc::default();
        self.scroll.reset(BELOW);
        self.receive(Page::First, Ok(page), cx);
        self.scroll.scroll_to(top);
        self.explore.update(cx, Explore::read);
    }
}
// end fork

impl Home {
    pub fn new(artwork: Entity<Artwork>, window: &Window, cx: &mut Context<Self>) -> Self {
        let explore = cx.new(|_| Explore::new(artwork.clone()));
        cx.observe(&explore, |home, _, cx| {
            let at = home.rows.len();
            home.scroll.remeasure_items(at..at + 1);
            cx.notify();
        })
        .detach();
        // fork
        let above = cx.new(|cx| HomeParts::new(true, cx));
        let below = cx.new(|cx| HomeParts::new(false, cx));
        let state = home_state(cx);
        cx.observe(&state, |home, _, cx| {
            let at = home.rows.len();
            home.scroll.remeasure_items(0..1);
            home.scroll.remeasure_items(at..at + 1);
            cx.notify();
        })
        .detach();
        // end fork
        let launch = cx.new(|cx| Launch::new(artwork.clone(), window, cx));
        nav::on_shown(cx, Self::come_back);
        super::session::on_account(cx, Self::account_changed); // fork: was select
        Self {
            client: None,
            // Measure the next shelf so the scroll limit never lands before an unmeasured item.
            scroll: ListState::new(BELOW, ListAlignment::Top, px(64.)),
            stood: Stood::default(),
            rising: None,
            artwork,
            explore,
            above, // fork
            below, // fork
            launch,
            rows: Rc::default(),
            account: None,
            avatar: None,
            background: None,
            continuation: None,
            mood: None,
            mood_open: false,
            request_task: None,
            loading: Some(Page::First),
            failure: None,
            kept: None,      // fork
            unloaded: false, // fork
            retrying: None,  // fork
            stopped: None,
            releases: false,
            downloaded_only: false,
            turning_off: false,
            chips: StripScroll::default(),
            account_open: false,
            account_anchor: Anchor::default(),
            measure: Anchor::default(),
            #[cfg(feature = "capture")]
            render_count: 0,
        }
    }

    /// What Home asks each time it comes to the front.
    pub(super) fn come_back(&mut self, cx: &mut Context<Self>) {
        self.launch.update(cx, Launch::read);
    }

    /// Home pressed while it shows goes up to the start, and from there loads anew (HomeScreen.kt:460).
    pub(super) fn reselected(&mut self, cx: &mut Context<Self>) {
        if self.scroll.logical_scroll_top().item_ix > 1 {
            self.rising = Some((self.down(), cx.background_executor().now()));
            cx.notify();
        } else {
            self.select(self.mood, cx);
        }
    }

    fn down(&self) -> f32 {
        -f32::from(self.scroll.scroll_px_offset_for_scrollbar().y)
    }

    fn rise(&mut self, window: &Window, cx: &App) {
        let Some((from, since)) = self.rising else {
            return;
        };
        let now = cx.background_executor().now();
        let left = from * (1. - Motion::Default.sample(now.saturating_duration_since(since)));
        if left < 0.5 || cx.reduce_motion() {
            self.scroll.scroll_to(ListOffset::default());
            self.rising = None;
        } else {
            self.scroll.scroll_by(px(left - self.down()));
            window.request_animation_frame();
        }
    }

    /// A mood that is already chosen stays as it is.
    fn choose(&mut self, mood: Option<usize>, cx: &mut Context<Self>) {
        if mood == self.mood {
            self.mood_open = false;
            cx.notify();
        } else {
            self.select(mood, cx);
        }
    }

    pub fn select(&mut self, mood: Option<usize>, cx: &mut Context<Self>) {
        self.keep(mood); // fork
        self.retrying = None; // fork
        self.unloaded = false; // fork
        self.mood = mood;
        self.mood_open = false;
        self.request_task = None;
        self.scroll.reset(BELOW);
        self.rows = Rc::default();
        self.continuation = None;
        self.background = None;
        self.releases = false;
        self.failure = None;
        self.loading = if self.stopped.is_some() || self.downloaded_only {
            None
        } else {
            Some(Page::First)
        };
        if self.loading.is_some() {
            self.request(Page::First, cx);
            self.explore.update(cx, Explore::read);
            self.come_back(cx);
        }
        cx.notify();
    }

    /// Takes out what has just been blocked, and a shelf nothing is left of.
    pub fn blocked(&mut self, blocked: &Blocked, cx: &mut Context<Self>) {
        for at in (0..self.rows.len()).rev() {
            let row = &self.rows[at];
            let cards = blocked.leaves(row.data());
            if cards.len() == row.data().cards.len() {
                continue;
            }
            let row = (!cards.is_empty()).then(|| Rc::new(row.with(cards)));
            self.scroll.splice(at..at + 1, usize::from(row.is_some()));
            Rc::make_mut(&mut self.rows).splice(at..at + 1, row);
            cx.notify();
        }
    }

    pub fn language_changed(&mut self, cx: &mut Context<Self>) {
        self.select(self.mood, cx);
    }

    /// The views it is made of beside itself.
    pub(super) fn parts(&self) -> [EntityId; 4] {
        // fork
        [
            self.explore.entity_id(),
            self.launch.entity_id(),
            self.above.entity_id(),
            self.below.entity_id(),
        ]
    }

    pub fn downloaded_only(&self) -> bool {
        self.downloaded_only
    }

    pub fn offline_changed(&mut self, enabled: bool, reload: bool, cx: &mut Context<Self>) {
        if self.downloaded_only == enabled || !enabled && self.turning_off {
            return;
        }
        self.downloaded_only = enabled;
        if reload {
            self.select(self.mood, cx);
        } else {
            cx.notify();
        }
    }

    pub fn offline_acknowledged(&mut self, enabled: bool, cx: &mut Context<Self>) {
        self.turning_off = false;
        self.offline_changed(enabled, true, cx);
    }

    pub fn offline_failed(&mut self, cx: &mut Context<Self>) {
        self.turning_off = false;
        cx.notify();
    }

    fn retry(&mut self, cx: &mut Context<Self>) {
        if self.downloaded_only {
            if !self.turning_off
                && let Some(client) = &self.client
            {
                self.turning_off = true;
                client.set_downloaded_only(false);
            }
        } else if self.loading.is_none() {
            let page = self.failure.unwrap_or(Page::First);
            self.request(page, cx);
        }
    }

    fn request(&mut self, page: Page, cx: &mut Context<Self>) {
        let Some(client) = &self.client else {
            return;
        };
        self.loading = Some(page);
        self.failure = None;
        // fork
        if page == Page::First {
            self.retrying = None;
            home_state(cx).update(cx, |own, cx| own.reload(cx));
        }
        // end fork
        let arg = match page {
            Page::First => self.mood.map(|i| MOODS[i].1.to_owned()),
            Page::More => self.continuation.clone(),
            Page::Releases => None,
        };
        let request = client.home(page, arg);
        self.request_task = Some(cx.spawn(async move |view, cx| {
            let result = request.await;
            let _ = view.update(cx, |home, cx| {
                if let Some(error) = home.receive(page, result, cx) {
                    super::session::fail(error, cx);
                }
            });
        }));
        cx.notify();
    }

    fn receive(
        &mut self,
        page: Page,
        result: anyhow::Result<HomePage>,
        cx: &mut Context<Self>,
    ) -> Option<anyhow::Error> {
        if self.stopped.is_some() || self.downloaded_only {
            return None;
        }
        self.loading = None;
        cx.notify();
        // fork
        if page == Page::First {
            self.unloaded = match &result {
                Ok(page) => page.shelves.is_empty(),
                Err(_) => true,
            };
            if self.unloaded {
                self.try_again(false, cx);
                if self.bring_back() {
                    super::session::toast(t!(home_offline_title), cx);
                    return None;
                }
            }
            self.kept = None;
        }
        // end fork
        match result {
            Ok(result) => {
                if page == Page::First {
                    self.account = result.account_name;
                    self.avatar = result.account_thumb_url;
                    self.background = result.background;
                }
                if page == Page::Releases {
                    self.releases = true;
                }
                self.continuation = result.continuation.filter(|token| {
                    !token.is_empty()
                        && (page != Page::More || self.continuation.as_ref() != Some(token))
                });
                let former = self.rows.len();
                Rc::make_mut(&mut self.rows).extend(
                    result
                        .shelves
                        .into_iter()
                        .map(|shelf| Rc::new(ShelfRow::new(shelf, page == Page::Releases))),
                );
                self.scroll.splice(former..former, self.rows.len() - former);
                if page == Page::First && !self.rows.is_empty() && self.continuation.is_none() {
                    self.more(cx);
                }
                None
            }
            Err(error) => {
                if page == Page::More {
                    // HomeViewModel marks pagination exhausted after failure, keeping what was already visible.
                    self.continuation = None;
                    self.more(cx);
                } else {
                    self.failure = Some(page);
                }
                Some(error)
            }
        }
    }

    pub fn stop(&mut self, reason: ServerExit, cx: &mut Context<Self>) {
        self.request_task = None;
        self.retrying = None; // fork
        self.stopped = Some(reason);
        self.loading = None;
        self.client = None;
        cx.notify();
    }

    fn more(&mut self, cx: &mut Context<Self>) {
        if self.loading.is_none()
            && self.failure.is_none()
            && self.stopped.is_none()
            && !self.downloaded_only
            && !self.releases
        {
            self.request(
                if self.continuation.is_some() {
                    Page::More
                } else {
                    Page::Releases
                },
                cx,
            );
        }
    }

    // fork
    /// Our parts with SimpMusic's `message` under them, or that alone in the middle.
    fn without_youtube(&self, message: OfflineErrorState, cx: &App) -> AnyElement {
        if self.above.read(cx).is_empty(cx) && self.below.read(cx).is_empty(cx) {
            return message.into_any_element();
        }
        div()
            .id("home-own")
            .size_full()
            .overflow_y_scroll()
            .pt(px(8.))
            .pb(px(MINI_PLAYER_CLEARANCE))
            .flex()
            .flex_col()
            .child(
                div()
                    .w_full()
                    .flex_shrink_0()
                    .px(px(15.))
                    .child(self.above.clone()),
            )
            .child(
                div()
                    .w_full()
                    .flex_shrink_0()
                    .px(px(15.))
                    .child(self.below.clone()),
            )
            .child(
                div()
                    .w_full()
                    .h(px(420.))
                    .flex_shrink_0()
                    .pt(px(24.))
                    .child(message),
            )
            .into_any_element()
    }
    // end fork

    /// Whose account it is and its menu, for the bar over the window.
    pub(super) fn account(&self, cx: &mut Context<Self>) -> Div {
        let weak = cx.weak_entity();
        let name = self.account.as_ref().filter(|s| !s.trim().is_empty());
        let signed_in = name.is_some();
        let avatar = Avatar {
            name: name.map_or_else(|| t!(guest).into(), |s| s.clone().into()),
            url: self
                .avatar
                .as_ref()
                .filter(|s| signed_in && !s.is_empty())
                .map(|s| s.clone().into()),
            artwork: self.artwork.clone(),
        };
        let mut menu = Menu::new("account-menu", self.account_anchor.clone())
            .width(280.)
            .radius(16.)
            .open(self.account_open)
            .on_dismiss(move |_, cx| {
                let _ = weak.update(cx, |this, cx| {
                    this.account_open = false;
                    cx.notify();
                });
            })
            .child({
                let avatar = avatar.clone();
                move || AccountGreeting {
                    avatar: avatar.clone(),
                    greeting: i18n::greeting(),
                }
            })
            .item(
                MenuItem::new(t!(notification), |_, cx| {
                    nav::open(Route::Notifications, cx)
                })
                .icon(Icon::Notifications),
            )
            .item(MenuItem::new(t!(help_and_feedback), super::menus::help).icon(Icon::Help));
        if !signed_in {
            let home = cx.weak_entity();
            menu = menu.footer(move || {
                let home = home.clone();
                div()
                    .px(px(16.))
                    .py(px(4.))
                    .w_full()
                    .flex()
                    .justify_center()
                    .child(
                        Button::new("login", t!(log_in_to_YouTube))
                            .fill_width()
                            .on_click(move |_, _, cx| {
                                let _ = home.update(cx, |home, cx| {
                                    home.account_open = false;
                                    cx.notify();
                                });
                                nav::open(Route::Login, cx);
                            }),
                    )
            });
        }
        div()
            .relative()
            .size(px(ROUND))
            .flex_shrink_0()
            .child(self.account_anchor.measure())
            .child(Tipped::new(
                "home_avatar",
                AccountButton {
                    avatar,
                    click: Box::new(cx.listener(|this, _, _, cx| {
                        this.account_open = !this.account_open;
                        cx.notify();
                    })),
                },
            ))
            .child(menu)
    }

    fn header(&self, scrolled: bool, window: &mut Window, cx: &mut Context<Self>) -> Div {
        let theme = Theme::current(cx);
        let rtl = LayoutDirection::global(cx).is_rtl();
        let fade = effects::bar_fade(scrolled, window, cx);
        let weak = cx.weak_entity();
        let loading = self.loading == Some(Page::First) && !self.downloaded_only;
        let strip = div()
            .items_center()
            .gap(px(4.))
            .child(
                Chip::new("all", t!(all))
                    .over_content()
                    .selected(!self.mood_open && self.mood.is_none())
                    .animated(loading)
                    .on_click(cx.listener(|this, _, _, cx| this.choose(None, cx))),
            )
            .child(Tipped::new(
                "home_moods",
                ExpandableChip::new("mood", t!(mood), MOODS.map(|(name, _)| i18n::raw(name)))
                    .over_content()
                    .animated(loading)
                    .expanded(self.mood_open)
                    .selected(self.mood)
                    .on_expanded_change({
                        let weak = weak.clone();
                        move |open, _, cx| {
                            let _ = weak.update(cx, |this, cx| {
                                this.mood_open = open;
                                cx.notify();
                            });
                        }
                    })
                    .on_select({
                        let weak = weak.clone();
                        move |index, _, cx| {
                            let _ = weak.update(cx, |this, cx| this.choose(Some(index), cx));
                        }
                    }),
            ));
        div()
            .absolute()
            .top_0()
            .left_0()
            .right_0()
            .h(px(HEADER))
            // The cards scroll under it, and are not to be pressed through it.
            .block_mouse_except_scroll()
            .flex()
            .items_center()
            .gap(px(8.))
            .px(px(16.))
            .when(rtl, |d| d.flex_row_reverse())
            .children((fade > 0.).then(|| {
                effects::bar_ultra_thin(theme.scheme.surface, theme.dark, fade)
                    .absolute()
                    .inset_0()
            }))
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(Strip::new("mood-strip", strip, self.chips.clone()).fade(32.)),
            )
    }
}

fn end_of_page() -> EndOfPage {
    EndOfPage::with_credit(i18n::year(), env!("SIMPMUSIC_VERSION"))
}

impl Render for Home {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        #[cfg(feature = "capture")]
        {
            self.render_count += 1;
        }
        Artwork::begin(&self.artwork, window, cx);
        self.rise(window, cx);
        let theme = Theme::current(cx);
        let top = self.scroll.logical_scroll_top();
        let scrolled = top.item_ix != 0 || top.offset_in_item > px(0.);
        let moving = self.stood.moved(&self.scroll);
        let width = self
            .measure
            .bounds()
            .map_or(window.viewport_size().width - px(304.), |bounds| {
                bounds.size.width
            });
        let art = self.artwork.clone();
        let shelves = self.rows.clone();
        let background = self.background.clone();
        let account = self.account.clone();
        let client = self.client.clone();
        let failure = self.failure;
        let loading = self.loading;
        let auto_more = loading.is_none() && failure.is_none() && !self.releases;
        let blank = shelves.is_empty();
        let weak = cx.weak_entity();
        // The moods and the chart come after the last shelf, once that is known to be the last.
        let explore =
            (self.releases || failure == Some(Page::Releases)).then(|| self.explore.clone());
        let body = if blank || self.downloaded_only || self.stopped.is_some() {
            div()
                .absolute()
                .top(px(HEADER))
                .left_0()
                .right_0()
                .bottom_0()
                .child(if let Some(reason) = self.stopped {
                    ServerStopped(reason).into_any_element()
                } else if loading == Some(Page::First) && !self.downloaded_only {
                    div()
                        .id("home-loading")
                        .test_support()
                        .size_full()
                        .flex()
                        .items_center()
                        .justify_center()
                        .child(LoadingIndicator::new("home-loading-dots"))
                        .into_any_element()
                } else {
                    let message = OfflineErrorState::new(
                        // fork
                        if self.downloaded_only {
                            "downloaded-only"
                        } else {
                            "home-failure"
                        },
                        self.downloaded_only,
                        cx.listener(|this, _, _, cx| this.retry(cx)),
                        |_, _, cx| nav::open(Route::Collection("downloaded".into()), cx),
                    );
                    self.without_youtube(message, cx) // fork
                })
                .into_any_element()
        } else {
            let state = self.scroll.clone();
            // fork
            let (above, below) = (self.above.clone(), self.below.clone());
            let own = home_state(cx).read(cx).revision;
            // end fork
            list(self.scroll.clone(), move |index, window, cx| {
                if let Some(row) = shelves.get(index) {
                    let (row, art, client) = (row.clone(), art.clone(), client.clone());
                    let (background, account) = (background.clone(), account.clone());
                    let list_state = state.clone();
                    let above = (index == 0).then(|| above.clone()); // fork
                    kept(
                        ("kept-shelf", index),
                        Keep {
                            artwork: &art.clone(),
                            width: None,
                            moving,
                        },
                        (
                            Rc::as_ptr(&row),
                            background.clone(),
                            account.clone(),
                            width,
                            client.is_some(),
                            above.as_ref().map(|_| own), // fork
                        ),
                        window,
                        cx,
                        move |window, cx| {
                            shelf(
                                row.clone(),
                                index,
                                above.clone().map(IntoElement::into_any_element), // fork
                                background.as_deref(),
                                account.as_deref(),
                                f32::from(width),
                                &art,
                                client.clone(),
                                &list_state,
                                moving,
                                window,
                                cx,
                            )
                            .into_any_element()
                        },
                    )
                } else if index == shelves.len() {
                    {
                        // fork
                        let below = explore.is_some().then(|| below.clone());
                        div()
                            .w_full()
                            .children(explore.clone())
                            .child(div().w_full().px(px(15.)).children(below))
                            .into_any_element()
                        // end fork
                    }
                } else {
                    let footer = div().w_full().relative().flex().flex_col();
                    if let Some(Page::Releases) = failure {
                        let weak = weak.clone();
                        return footer
                            .child(div().flex().justify_center().child(
                                Button::new("retry-more", t!(retry)).on_click(move |_, _, cx| {
                                    let _ = weak.update(cx, Home::retry);
                                }),
                            ))
                            .child(end_of_page())
                            .into_any_element();
                    }
                    if loading == Some(Page::More) {
                        return footer
                            .h(px(200.))
                            .items_center()
                            .justify_center()
                            .child(LoadingIndicator::new("home-paginating"))
                            .into_any_element();
                    }
                    footer
                        .children(auto_more.then(|| {
                            let weak = weak.clone();
                            canvas(
                                move |bounds, window, cx| {
                                    if window.content_mask().bounds.intersect(&bounds).size.height
                                        > px(0.)
                                    {
                                        window.defer(cx, move |_, cx| {
                                            let _ = weak.update(cx, Home::more);
                                        });
                                    }
                                },
                                |_, _, _, _| {},
                            )
                            .w_full()
                            .h(px(1.))
                        }))
                        .child(end_of_page())
                        .into_any_element()
                }
            })
            .size_full()
            .into_any_element()
        };
        div()
            .size_full()
            .relative()
            .overflow_hidden()
            .bg(theme.panel_bg())
            .child(self.measure.measure())
            .child(body)
            .children(
                (!blank && !self.downloaded_only && self.stopped.is_none()).then(|| {
                    div()
                        .absolute()
                        .top(px(HEADER))
                        .bottom(px(MINI_PLAYER_CLEARANCE))
                        .right_0()
                        .w(px(4.))
                        .child(Scrollbar::vertical("home-scrollbar", self.scroll.clone()))
                }),
            )
            .child(self.header(scrolled, window, cx))
            .child(self.launch.clone())
            .id("home-viewport")
            .test_support()
    }
}
