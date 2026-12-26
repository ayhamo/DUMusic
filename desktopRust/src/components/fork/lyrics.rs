/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the lyrics' offset bar has more than SimpMusic's.

use crate::{
    components::{Act, guard, text::Text},
    effects::interactive,
    theme::typography::Role,
};
use gpui_kit::{base::TestSupportExt as _, *};

/// What an offset is for. A press goes on to the next one.
#[derive(Clone)]
pub struct OffsetTarget {
    pub label: SharedString,
    pub next: Act,
}

/// The offset with what it is for under it, both one button.
pub fn offset_of(value: Div, target: Option<OffsetTarget>, ink: Hsla) -> AnyElement {
    let Some(OffsetTarget { label, next }) = target else {
        return value.into_any_element();
    };
    let label = Text::new(label)
        .role(Role::LabelSmall)
        .color(ink)
        .align(TextAlign::Center)
        .lines(1);
    let both = div()
        .flex()
        .flex_col()
        .items_center()
        .child(value)
        .child(div().max_w(px(112.)).underline().child(label));
    div()
        .id("lyrics-offset-next")
        .test_support()
        .cursor_pointer()
        .on_click(guard(Box::new(move |_, window, cx| next(window, cx))))
        .child(interactive("lyrics-offset-next-press", ink, 16., both))
        .into_any_element()
}
