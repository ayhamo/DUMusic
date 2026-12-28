/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the mix file's own names are called.

use crate::t;

pub(super) fn kind(name: &str) -> &str {
    match name {
        "blend" => t!(transition_kind_blend),
        "glide" => t!(transition_kind_glide),
        "loop" => t!(transition_kind_loop),
        "filter" => t!(transition_kind_filter),
        "fade" => t!(transition_kind_fade),
        "handover" => t!(transition_kind_handover),
        "bridge" => t!(transition_kind_bridge),
        "dropin" => t!(transition_kind_dropin),
        "muffle" => t!(transition_kind_muffle),
        "echo" => t!(transition_kind_echo),
        _ => name,
    }
}

/// As it stands after "Auto · ".
pub(super) fn short_kind(name: &str) -> &str {
    match name {
        "glide" => t!(transition_beat_match_glide),
        "loop" => t!(transition_style_loop),
        "filter" => t!(automix_ov_short_filter),
        "bridge" => t!(automix_ov_short_bridge),
        _ => kind(name),
    }
}

pub(super) fn style(name: &str) -> &str {
    match name {
        "auto" => t!(transition_style_auto),
        "custom" => t!(transition_style_custom),
        "smooth" => t!(transition_style_smooth),
        "rise" => t!(transition_style_rise),
        "wave" => t!(transition_style_wave),
        "blend" => t!(transition_style_blend),
        "slam" => t!(transition_style_slam),
        "melt" => t!(transition_style_melt),
        "afterglow" => t!(transition_style_afterglow),
        "surge" => t!(transition_style_surge),
        "dissolve" => t!(transition_style_dissolve),
        "none" => t!(transition_style_none),
        "loop" => t!(transition_style_loop),
        _ => name,
    }
}

pub(super) fn beat_match(name: &str) -> &str {
    match name {
        "auto" => t!(transition_beat_match_auto),
        "sync" => t!(transition_beat_match_sync),
        "glide" => t!(transition_beat_match_glide),
        "off" => t!(transition_beat_match_off),
        _ => name,
    }
}

pub(super) fn lane(name: &str) -> &str {
    match name {
        "volume" => t!(transition_lane_volume),
        "eq" => t!(transition_lane_eq),
        "effect" => t!(transition_lane_effect),
        "fx" => t!(transition_lane_fx),
        "looping" => t!(transition_lane_looping),
        _ => name,
    }
}

pub(super) fn shape(name: &str) -> &str {
    match name {
        "smooth" => t!(transition_shape_smooth),
        "crossfade" => t!(transition_shape_crossfade),
        "overlap" => t!(transition_shape_overlap),
        "cutInFadeOut" => t!(transition_shape_cut_in_fade_out),
        "fadeInCutOut" => t!(transition_shape_fade_in_cut_out),
        "centerCut" => t!(transition_shape_center_cut),
        "fadeInFadeOut" => t!(transition_shape_fade_in_fade_out),
        "fadeInFastOut" => t!(transition_shape_fade_in_fast_out),
        "fadeIn1BarCutOut" => t!(transition_shape_fade_in1_bar_cut_out),
        "overlap1BarCutOut" => t!(transition_shape_overlap1_bar_cut_out),
        "centerBassSwap" => t!(transition_shape_center_bass_swap),
        "endBassSwap" => t!(transition_shape_end_bass_swap),
        "startBassSwap" => t!(transition_shape_start_bass_swap),
        "threeBandFade" => t!(transition_shape_three_band_fade),
        "quickBassCut" => t!(transition_shape_quick_bass_cut),
        "longBassCut" => t!(transition_shape_long_bass_cut),
        "bassFadeOut" => t!(transition_shape_bass_fade_out),
        "none" => t!(transition_shape_none),
        "lpOut" => t!(transition_shape_lp_out),
        "lpIn" => t!(transition_shape_lp_in),
        "hpOut" => t!(transition_shape_hp_out),
        "hpIn" => t!(transition_shape_hp_in),
        "lpBoth" => t!(transition_shape_lp_both),
        "hpBoth" => t!(transition_shape_hp_both),
        "lpInHpOut" => t!(transition_shape_lp_in_hp_out),
        "hpInLpOut" => t!(transition_shape_hp_in_lp_out),
        "hpHalfOut" => t!(transition_shape_hp_half_out),
        "noiseOutEnd" => t!(transition_shape_noise_out_end),
        "echo1CutEnd" => t!(transition_shape_echo1_cut_end),
        "echo34CutEnd" => t!(transition_shape_echo34_cut_end),
        "echoHalfCutEnd" => t!(transition_shape_echo_half_cut_end),
        "echo1OutEnd" => t!(transition_shape_echo1_out_end),
        "echo34OutEnd" => t!(transition_shape_echo34_out_end),
        "echoHalfOutEnd" => t!(transition_shape_echo_half_out_end),
        "delay34CutEnd" => t!(transition_shape_delay34_cut_end),
        "delayHalfCutEnd" => t!(transition_shape_delay_half_cut_end),
        "reverbCutEnd" => t!(transition_shape_reverb_cut_end),
        "reverbOutEnd" => t!(transition_shape_reverb_out_end),
        "reverbOutCenter" => t!(transition_shape_reverb_out_center),
        "loop1" => t!(transition_shape_loop1),
        "loop2" => t!(transition_shape_loop2),
        "loop4" => t!(transition_shape_loop4),
        "loop8" => t!(transition_shape_loop8),
        "loop16" => t!(transition_shape_loop16),
        "draw" => t!(transition_shape_draw),
        _ => name,
    }
}
