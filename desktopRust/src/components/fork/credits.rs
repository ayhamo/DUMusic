/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Whose work this app is, on the credits page.

use crate::{
    components::{Click, Follow, guard, text::Text},
    t,
    theme::typography::Role,
};
use gpui_kit::{base::Button as Behavior, prelude::*, *};

const SIMPMUSIC: &str = "https://github.com/maxrave-dev/SimpMusic";

fn link(id: impl Into<ElementId>, name: SharedString, click: Click) -> Behavior {
    Behavior::new(id)
        .role(gpui_kit::Role::Link)
        .accessibility_label(name)
        .cursor_pointer()
        .on_click(guard(click))
}

/// What the app is based on, as SimpMusic's license asks for it.
#[derive(IntoElement)]
pub struct ForkCredit(pub(crate) Follow);
impl RenderOnce for ForkCredit {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        let centered = |text: &'static str, role| {
            div()
                .w_full()
                .child(Text::new(text).role(role).align(TextAlign::Center))
        };
        let open = self.0;
        div()
            .w_full()
            .child(
                link(
                    "credits-based-on",
                    t!(fork_based_on).into(),
                    Box::new(move |_, window, cx| open(SIMPMUSIC, window, cx)),
                )
                .child(
                    centered(t!(fork_based_on), Role::TitleSmall)
                        .px(px(25.))
                        .py(px(12.)),
                ),
            )
            .child(centered(t!(fork_modified), Role::BodySmall).px(px(25.)))
    }
}

struct Work {
    name: &'static str,
    license: &'static str,
    /// On GitHub.
    place: &'static str,
    used_for: &'static str,
}

fn works() -> [Work; 12] {
    let work = |name, license, place, used_for| Work {
        name,
        license,
        place,
        used_for,
    };
    let (analysis, sources) = (t!(fork_added_analysis), t!(fork_added_sources));
    [
        work(
            "Metrolist",
            "GPL-3.0",
            "MetrolistGroup/Metrolist",
            t!(fork_added_metrolist),
        ),
        work(
            "AutoMix by heydavidf",
            "AGPL-3.0",
            "heydavidf/automix",
            t!(fork_added_automix),
        ),
        work("Beat This!", "MIT", "CPJKU/beat_this", analysis),
        work(
            "FireRedVAD",
            "Apache-2.0",
            "FireRedTeam/FireRedVAD",
            analysis,
        ),
        work("ONNX Runtime", "MIT", "microsoft/onnxruntime", analysis),
        work("Essentia", "AGPL-3.0", "MTG/essentia", analysis),
        work("Prism", "GPL-3.0", "Yigder/Prism", t!(fork_added_prism)),
        work(
            "YouLyPlus",
            "MIT",
            "ibratabian17/YouLyPlus",
            t!(fork_added_youlyplus),
        ),
        work("Coil", "Apache-2.0", "coil-kt/coil", t!(fork_added_coil)),
        work("smbj", "Apache-2.0", "hierynomus/smbj", sources),
        work("mbassador", "MIT", "bennidi/mbassador", sources),
        work(
            "Jellyfin Kotlin SDK",
            "LGPL-3.0",
            "jellyfin/jellyfin-sdk-kotlin",
            sources,
        ),
    ]
}

/// The other people's work that came with our changes.
#[derive(IntoElement)]
pub struct AddedCredits(pub(crate) Follow);
impl RenderOnce for AddedCredits {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        let row = || div().w_full().px(px(25.)).py(px(5.));
        div()
            .w_full()
            .pt(px(10.))
            .child(row().child(Text::new(t!(fork_added)).role(Role::TitleSmall)))
            .children(works().map(|work| {
                let open = self.0.clone();
                let name = SharedString::from(format!("{} ({})", work.name, work.license));
                link(
                    work.place,
                    name.clone(),
                    Box::new(move |_, window, cx| {
                        open(&format!("https://github.com/{}", work.place), window, cx)
                    }),
                )
                .child(
                    row()
                        .child(Text::new(name).role(Role::BodyMedium))
                        .child(Text::new(work.used_for).role(Role::BodySmall)),
                )
            }))
    }
}
