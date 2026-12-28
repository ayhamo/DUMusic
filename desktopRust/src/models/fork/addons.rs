/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The add-ons that lend songs in better quality, and what they do for the song playing.

use crate::{models::player::Player, t};
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Addon {
    pub id: String,
    pub name: String,
    /// The only part of its address the server tells.
    pub host: String,
    pub enabled: bool,
    /// None asks for its best.
    pub quality: Option<String>,
    pub qualities: Vec<Quality>,
    pub agent: Agent,
    pub limits: Limits,
    /// Not so when its address cannot be read any more, as on another computer: it has to be added again.
    pub usable: bool,
    pub pause: Option<Pause>,
}

impl Addon {
    pub fn on(&self) -> bool {
        self.enabled && self.usable
    }
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Quality {
    pub value: String,
    pub label: String,
}

/// It is left alone for so long.
#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Pause {
    pub why: String,
    pub minutes: i64,
}

impl Pause {
    pub fn text(&self) -> String {
        t!(addons_paused, self.minutes, self.why)
    }
}

/// The browser an add-on sees.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Agent {
    Firefox,
    Edge,
}

/// How often an add-on may be asked.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Limits {
    Automatic,
    Torbox,
    Gentle,
    None,
}

/// Why something did not work, in words to show, or None when it did.
#[derive(Deserialize)]
pub struct Answer {
    pub why: Option<String>,
}

/// Where one song comes from: an add-on's id, `YOUTUBE`, or None while the app chooses.
#[derive(Deserialize)]
pub struct SongSource {
    pub source: Option<String>,
}
pub const YOUTUBE: &str = "youtube";

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Badge {
    Atmos,
    HiRes,
    Lossless,
    High,
}

/// What the add-ons have to say about the song playing.
#[derive(Clone, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PlayingQuality {
    pub video_id: String,
    pub badge: Option<Badge>,
    /// A better copy is being looked for.
    pub looking: bool,
    /// An add-on's copy plays, not YouTube's.
    pub from_addon: bool,
    pub details: Option<String>,
    /// The add-ons can be asked for this song at all.
    pub changeable: bool,
    /// A copy that is on its way, or waits for its turn.
    pub coming: Option<Coming>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum CopyStep {
    Asking,
    Getting,
    Fitting,
    Switching,
    Ready,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub struct Coming {
    pub step: CopyStep,
    pub lossless: bool,
}

impl PlayingQuality {
    pub fn badge(&self) -> Option<&'static str> {
        if self.looking {
            return Some(t!(addons_looking));
        }
        self.badge.map(|badge| match badge {
            Badge::Atmos => t!(quality_atmos),
            Badge::HiRes => t!(quality_hi_res),
            Badge::Lossless => t!(quality_lossless),
            Badge::High => t!(quality_high),
        })
    }
}

impl Player {
    /// "Lossless" or "Upgrading quality", for the styles that have no line of figures.
    pub fn badge(&self) -> Option<&'static str> {
        self.addon.as_ref()?.badge()
    }

    /// The line of figures: the badge, then those of the copy that plays.
    pub(in crate::models) fn with_badge(&self, youtube: Option<String>) -> Option<String> {
        let copy = self.addon.as_ref().filter(|now| now.from_addon);
        let figures = copy.and_then(|now| now.details.clone()).or(youtube);
        let badge = self.badge().map(str::to_owned);
        let parts: Vec<_> = badge.into_iter().chain(figures).collect();
        (!parts.is_empty()).then(|| parts.join(" · "))
    }
}

/// How the last song asked for as a file is doing.
#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Saving {
    /// An add-on is on that allows it.
    pub offered: bool,
    pub song: Option<SavingSong>,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SavingSong {
    pub video_id: String,
    pub step: Step,
    pub percent: Option<i32>,
    pub file_name: Option<String>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "snake_case")]
pub enum Step {
    AskMobileData,
    Looking,
    Loading,
    Done,
    NoLosslessCopy,
    LimitReached,
    Network,
    Disk,
}

impl Saving {
    pub fn working(&self) -> bool {
        let step = self.song.as_ref().map(|song| song.step);
        matches!(step, Some(Step::Looking | Step::Loading))
    }

    pub fn of(&self, id: &str) -> Option<&SavingSong> {
        self.song.as_ref().filter(|song| song.video_id == id)
    }
}

impl SavingSong {
    pub fn text(&self) -> String {
        match self.step {
            Step::AskMobileData => t!(addons_save_metered).into(),
            Step::Looking => t!(addons_save_looking).into(),
            Step::Loading => {
                let percent = self.percent.map(|percent| format!("{percent}%"));
                t!(addons_save_loading, percent.unwrap_or_default())
            }
            Step::Done => t!(addons_save_done, self.file_name.clone().unwrap_or_default()),
            Step::NoLosslessCopy => t!(addons_save_none).into(),
            Step::LimitReached => t!(addons_save_limit).into(),
            Step::Network => t!(addons_save_network).into(),
            Step::Disk => t!(addons_save_disk).into(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn quality(badge: Option<Badge>, from_addon: bool, details: Option<&str>) -> PlayingQuality {
        PlayingQuality {
            video_id: "id".into(),
            badge,
            looking: false,
            from_addon,
            details: details.map(str::to_owned),
            changeable: true,
            coming: None,
        }
    }

    fn line(addon: Option<PlayingQuality>, youtube: Option<&str>) -> Option<String> {
        let player = Player {
            addon,
            ..Player::default()
        };
        player.with_badge(youtube.map(str::to_owned))
    }

    #[test]
    fn the_line_has_the_figures_of_the_copy_that_plays() {
        let youtube = Some("154 kbps");
        assert_eq!(line(None, youtube).as_deref(), youtube);
        assert_eq!(line(None, None), None);
        let lossless = quality(Some(Badge::Lossless), true, Some("FLAC 24-bit 96 kHz"));
        assert_eq!(
            line(Some(lossless), youtube).unwrap(),
            format!("{} · FLAC 24-bit 96 kHz", t!(quality_lossless))
        );
        let looking = PlayingQuality {
            looking: true,
            ..quality(None, false, None)
        };
        assert_eq!(
            line(Some(looking), youtube).unwrap(),
            format!("{} · 154 kbps", t!(addons_looking))
        );
        assert_eq!(line(Some(quality(None, false, None)), None), None);
    }

    #[test]
    fn a_song_being_saved_is_not_another_one() {
        let saving: Saving = serde_json::from_str(
            r#"{"offered":true,"song":{"videoId":"a","step":"loading","percent":7,"fileName":null}}"#,
        )
        .unwrap();
        assert!(saving.working() && saving.of("b").is_none());
        assert_eq!(
            saving.of("a").unwrap().text(),
            t!(addons_save_loading, "7%")
        );
    }
}
