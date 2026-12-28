/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import org.jetbrains.compose.resources.StringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_curve_bass
import simpmusic.composeapp.generated.resources.automix_ov_curve_delay
import simpmusic.composeapp.generated.resources.automix_ov_curve_echo
import simpmusic.composeapp.generated.resources.automix_ov_curve_high
import simpmusic.composeapp.generated.resources.automix_ov_curve_highpass
import simpmusic.composeapp.generated.resources.automix_ov_curve_lowpass
import simpmusic.composeapp.generated.resources.automix_ov_curve_mid
import simpmusic.composeapp.generated.resources.automix_ov_curve_noise
import simpmusic.composeapp.generated.resources.automix_ov_curve_reverb
import simpmusic.composeapp.generated.resources.automix_ov_curve_volume
import simpmusic.composeapp.generated.resources.automix_ov_short_bridge
import simpmusic.composeapp.generated.resources.automix_ov_short_filter
import simpmusic.composeapp.generated.resources.transition_beat_match_auto
import simpmusic.composeapp.generated.resources.transition_beat_match_glide
import simpmusic.composeapp.generated.resources.transition_beat_match_off
import simpmusic.composeapp.generated.resources.transition_beat_match_sync
import simpmusic.composeapp.generated.resources.transition_kind_blend
import simpmusic.composeapp.generated.resources.transition_kind_bridge
import simpmusic.composeapp.generated.resources.transition_kind_dropin
import simpmusic.composeapp.generated.resources.transition_kind_echo
import simpmusic.composeapp.generated.resources.transition_kind_fade
import simpmusic.composeapp.generated.resources.transition_kind_filter
import simpmusic.composeapp.generated.resources.transition_kind_glide
import simpmusic.composeapp.generated.resources.transition_kind_handover
import simpmusic.composeapp.generated.resources.transition_kind_loop
import simpmusic.composeapp.generated.resources.transition_kind_muffle
import simpmusic.composeapp.generated.resources.transition_lane_effect
import simpmusic.composeapp.generated.resources.transition_lane_eq
import simpmusic.composeapp.generated.resources.transition_lane_fx
import simpmusic.composeapp.generated.resources.transition_lane_looping
import simpmusic.composeapp.generated.resources.transition_lane_volume
import simpmusic.composeapp.generated.resources.transition_shape_bass_fade_out
import simpmusic.composeapp.generated.resources.transition_shape_center_bass_swap
import simpmusic.composeapp.generated.resources.transition_shape_center_cut
import simpmusic.composeapp.generated.resources.transition_shape_crossfade
import simpmusic.composeapp.generated.resources.transition_shape_cut_in_fade_out
import simpmusic.composeapp.generated.resources.transition_shape_delay34_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_delay_half_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_draw
import simpmusic.composeapp.generated.resources.transition_shape_echo1_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_echo1_out_end
import simpmusic.composeapp.generated.resources.transition_shape_echo34_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_echo34_out_end
import simpmusic.composeapp.generated.resources.transition_shape_echo_half_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_echo_half_out_end
import simpmusic.composeapp.generated.resources.transition_shape_end_bass_swap
import simpmusic.composeapp.generated.resources.transition_shape_fade_in1_bar_cut_out
import simpmusic.composeapp.generated.resources.transition_shape_fade_in_cut_out
import simpmusic.composeapp.generated.resources.transition_shape_fade_in_fade_out
import simpmusic.composeapp.generated.resources.transition_shape_fade_in_fast_out
import simpmusic.composeapp.generated.resources.transition_shape_hp_both
import simpmusic.composeapp.generated.resources.transition_shape_hp_half_out
import simpmusic.composeapp.generated.resources.transition_shape_hp_in
import simpmusic.composeapp.generated.resources.transition_shape_hp_in_lp_out
import simpmusic.composeapp.generated.resources.transition_shape_hp_out
import simpmusic.composeapp.generated.resources.transition_shape_long_bass_cut
import simpmusic.composeapp.generated.resources.transition_shape_loop1
import simpmusic.composeapp.generated.resources.transition_shape_loop16
import simpmusic.composeapp.generated.resources.transition_shape_loop2
import simpmusic.composeapp.generated.resources.transition_shape_loop4
import simpmusic.composeapp.generated.resources.transition_shape_loop8
import simpmusic.composeapp.generated.resources.transition_shape_lp_both
import simpmusic.composeapp.generated.resources.transition_shape_lp_in
import simpmusic.composeapp.generated.resources.transition_shape_lp_in_hp_out
import simpmusic.composeapp.generated.resources.transition_shape_lp_out
import simpmusic.composeapp.generated.resources.transition_shape_noise_out_end
import simpmusic.composeapp.generated.resources.transition_shape_none
import simpmusic.composeapp.generated.resources.transition_shape_overlap
import simpmusic.composeapp.generated.resources.transition_shape_overlap1_bar_cut_out
import simpmusic.composeapp.generated.resources.transition_shape_quick_bass_cut
import simpmusic.composeapp.generated.resources.transition_shape_reverb_cut_end
import simpmusic.composeapp.generated.resources.transition_shape_reverb_out_center
import simpmusic.composeapp.generated.resources.transition_shape_reverb_out_end
import simpmusic.composeapp.generated.resources.transition_shape_smooth
import simpmusic.composeapp.generated.resources.transition_shape_start_bass_swap
import simpmusic.composeapp.generated.resources.transition_shape_three_band_fade
import simpmusic.composeapp.generated.resources.transition_style_afterglow
import simpmusic.composeapp.generated.resources.transition_style_auto
import simpmusic.composeapp.generated.resources.transition_style_blend
import simpmusic.composeapp.generated.resources.transition_style_custom
import simpmusic.composeapp.generated.resources.transition_style_dissolve
import simpmusic.composeapp.generated.resources.transition_style_loop
import simpmusic.composeapp.generated.resources.transition_style_melt
import simpmusic.composeapp.generated.resources.transition_style_none
import simpmusic.composeapp.generated.resources.transition_style_rise
import simpmusic.composeapp.generated.resources.transition_style_slam
import simpmusic.composeapp.generated.resources.transition_style_smooth
import simpmusic.composeapp.generated.resources.transition_style_surge
import simpmusic.composeapp.generated.resources.transition_style_wave

/** What a transition is, by [com.maxrave.domain.fork.TransitionPicture.kind]. */
internal val transitionKinds: Map<String, StringResource> =
    mapOf(
        "blend" to Res.string.transition_kind_blend,
        "glide" to Res.string.transition_kind_glide,
        "loop" to Res.string.transition_kind_loop,
        "filter" to Res.string.transition_kind_filter,
        "fade" to Res.string.transition_kind_fade,
        "handover" to Res.string.transition_kind_handover,
        "bridge" to Res.string.transition_kind_bridge,
        "dropin" to Res.string.transition_kind_dropin,
        "muffle" to Res.string.transition_kind_muffle,
        "echo" to Res.string.transition_kind_echo,
    )

/** The styles to pick from. */
internal val transitionStyles: Map<String, StringResource> =
    mapOf(
        "auto" to Res.string.transition_style_auto,
        "custom" to Res.string.transition_style_custom,
        "smooth" to Res.string.transition_style_smooth,
        "rise" to Res.string.transition_style_rise,
        "wave" to Res.string.transition_style_wave,
        "blend" to Res.string.transition_style_blend,
        "slam" to Res.string.transition_style_slam,
        "melt" to Res.string.transition_style_melt,
        "afterglow" to Res.string.transition_style_afterglow,
        "surge" to Res.string.transition_style_surge,
        "dissolve" to Res.string.transition_style_dissolve,
        "none" to Res.string.transition_style_none,
        "loop" to Res.string.transition_style_loop,
    )

/** How the two tempos are brought together. */
internal val beatMatches: Map<String, StringResource> =
    mapOf(
        "auto" to Res.string.transition_beat_match_auto,
        "sync" to Res.string.transition_beat_match_sync,
        "glide" to Res.string.transition_beat_match_glide,
        "off" to Res.string.transition_beat_match_off,
    )

/** The curves of a transition. */
internal val transitionLanes: Map<String, StringResource> =
    mapOf(
        "volume" to Res.string.transition_lane_volume,
        "eq" to Res.string.transition_lane_eq,
        "effect" to Res.string.transition_lane_effect,
        "fx" to Res.string.transition_lane_fx,
        "looping" to Res.string.transition_lane_looping,
    )

/** The shapes a curve can have. */
internal val transitionShapes: Map<String, StringResource> =
    mapOf(
        "smooth" to Res.string.transition_shape_smooth,
        "crossfade" to Res.string.transition_shape_crossfade,
        "overlap" to Res.string.transition_shape_overlap,
        "cutInFadeOut" to Res.string.transition_shape_cut_in_fade_out,
        "fadeInCutOut" to Res.string.transition_shape_fade_in_cut_out,
        "centerCut" to Res.string.transition_shape_center_cut,
        "fadeInFadeOut" to Res.string.transition_shape_fade_in_fade_out,
        "fadeInFastOut" to Res.string.transition_shape_fade_in_fast_out,
        "fadeIn1BarCutOut" to Res.string.transition_shape_fade_in1_bar_cut_out,
        "overlap1BarCutOut" to Res.string.transition_shape_overlap1_bar_cut_out,
        "centerBassSwap" to Res.string.transition_shape_center_bass_swap,
        "endBassSwap" to Res.string.transition_shape_end_bass_swap,
        "startBassSwap" to Res.string.transition_shape_start_bass_swap,
        "threeBandFade" to Res.string.transition_shape_three_band_fade,
        "quickBassCut" to Res.string.transition_shape_quick_bass_cut,
        "longBassCut" to Res.string.transition_shape_long_bass_cut,
        "bassFadeOut" to Res.string.transition_shape_bass_fade_out,
        "none" to Res.string.transition_shape_none,
        "lpOut" to Res.string.transition_shape_lp_out,
        "lpIn" to Res.string.transition_shape_lp_in,
        "hpOut" to Res.string.transition_shape_hp_out,
        "hpIn" to Res.string.transition_shape_hp_in,
        "lpBoth" to Res.string.transition_shape_lp_both,
        "hpBoth" to Res.string.transition_shape_hp_both,
        "lpInHpOut" to Res.string.transition_shape_lp_in_hp_out,
        "hpInLpOut" to Res.string.transition_shape_hp_in_lp_out,
        "hpHalfOut" to Res.string.transition_shape_hp_half_out,
        "noiseOutEnd" to Res.string.transition_shape_noise_out_end,
        "echo1CutEnd" to Res.string.transition_shape_echo1_cut_end,
        "echo34CutEnd" to Res.string.transition_shape_echo34_cut_end,
        "echoHalfCutEnd" to Res.string.transition_shape_echo_half_cut_end,
        "echo1OutEnd" to Res.string.transition_shape_echo1_out_end,
        "echo34OutEnd" to Res.string.transition_shape_echo34_out_end,
        "echoHalfOutEnd" to Res.string.transition_shape_echo_half_out_end,
        "delay34CutEnd" to Res.string.transition_shape_delay34_cut_end,
        "delayHalfCutEnd" to Res.string.transition_shape_delay_half_cut_end,
        "reverbCutEnd" to Res.string.transition_shape_reverb_cut_end,
        "reverbOutEnd" to Res.string.transition_shape_reverb_out_end,
        "reverbOutCenter" to Res.string.transition_shape_reverb_out_center,
        "loop1" to Res.string.transition_shape_loop1,
        "loop2" to Res.string.transition_shape_loop2,
        "loop4" to Res.string.transition_shape_loop4,
        "loop8" to Res.string.transition_shape_loop8,
        "loop16" to Res.string.transition_shape_loop16,
        "draw" to Res.string.transition_shape_draw,
    )

/** As a kind stands after "Auto · ". */
private val shortKinds: Map<String, StringResource> =
    mapOf(
        "glide" to Res.string.transition_beat_match_glide,
        "loop" to Res.string.transition_style_loop,
        "filter" to Res.string.automix_ov_short_filter,
        "bridge" to Res.string.automix_ov_short_bridge,
    )

/** The curves of a lane that can be drawn. */
internal val drawnCurves: Map<String, List<String>> =
    mapOf(
        "volume" to listOf("gain"),
        "eq" to listOf("bassDb", "midDb", "highDb"),
        "effect" to listOf("lowpassHz", "highpassHz", "noise"),
        "fx" to listOf("echoSend", "reverbSend", "delaySend"),
    )

internal val curveNames: Map<String, StringResource> =
    mapOf(
        "gain" to Res.string.automix_ov_curve_volume,
        "bassDb" to Res.string.automix_ov_curve_bass,
        "midDb" to Res.string.automix_ov_curve_mid,
        "highDb" to Res.string.automix_ov_curve_high,
        "lowpassHz" to Res.string.automix_ov_curve_lowpass,
        "highpassHz" to Res.string.automix_ov_curve_highpass,
        "noise" to Res.string.automix_ov_curve_noise,
        "echoSend" to Res.string.automix_ov_curve_echo,
        "reverbSend" to Res.string.automix_ov_curve_reverb,
        "delaySend" to Res.string.automix_ov_curve_delay,
    )

/** What one of the mix file's own names is called; the name itself when it has none here. */
internal fun Map<String, StringResource>.said(name: String): Said = this[name]?.let { say(it) } ?: Said.Plain(name)

internal fun shortKind(name: String): Said = shortKinds[name]?.let { say(it) } ?: transitionKinds.said(name)
