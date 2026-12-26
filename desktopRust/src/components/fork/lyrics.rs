/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the lyrics have more than SimpMusic's: what an offset is for, and the sides of a duet.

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

/// How far a row of words moves to stand on `side`, with this much of the width free: it stands where its language
/// begins. None leaves it there.
pub fn to_side(side: Option<TextAlign>, rtl: bool, free: Pixels) -> Pixels {
    let at = if rtl { free } else { px(0.) };
    match side {
        None => px(0.),
        Some(TextAlign::Left) => -at,
        Some(TextAlign::Center) => free / 2. - at,
        Some(TextAlign::Right) => free - at,
    }
}

#[cfg(test)]
mod tests {
    use super::to_side;
    use gpui_kit::{TextAlign, px};

    #[test]
    fn a_row_stands_on_its_singers_side_whichever_way_it_reads() {
        for rtl in [false, true] {
            let begins = if rtl { 60. } else { 0. };
            let at = |side| px(begins) + to_side(side, rtl, px(60.));
            assert_eq!(at(None), px(begins));
            assert_eq!(at(Some(TextAlign::Left)), px(0.));
            assert_eq!(at(Some(TextAlign::Center)), px(30.));
            assert_eq!(at(Some(TextAlign::Right)), px(60.));
        }
    }
}
