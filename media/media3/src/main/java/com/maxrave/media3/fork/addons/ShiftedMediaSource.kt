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
package com.maxrave.media3.fork.addons

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * [source] on another clock: its moment `t + offsetUs` plays at `t`. Position, seeks, length and every timestamp
 * follow, so lyrics, mixes and analyses made for YouTube's audio fit a copy that begins earlier or later. (Media3 can
 * cut a source's beginning, but keeps the old times inside, and can't move one the other way.)
 */
@OptIn(UnstableApi::class)
internal class ShiftedMediaSource(source: MediaSource, private val offsetUs: Long) : WrappingMediaSource(source) {
    override fun getInitialTimeline(): Timeline? = super.getInitialTimeline()?.let(::shifted)

    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) = refreshSourceInfo(shifted(newTimeline))

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod = Period(super.createPeriod(id, allocator, inside(startPositionUs)))

    override fun releasePeriod(mediaPeriod: MediaPeriod) = super.releasePeriod((mediaPeriod as Period).inner)

    /** The copy's own time; it has nothing before its beginning. */
    private fun inside(timeUs: Long) = (timeUs + offsetUs).coerceAtLeast(0)

    /** Keeps "unknown" and "to the end" as they are. */
    private fun outside(timeUs: Long) = if (timeUs == C.TIME_UNSET || timeUs == C.TIME_END_OF_SOURCE) timeUs else timeUs - offsetUs

    private fun shifted(timeline: Timeline): Timeline =
        object : ForwardingTimeline(timeline) {
            override fun getWindow(
                windowIndex: Int,
                window: Window,
                defaultPositionProjectionUs: Long,
            ): Window = super.getWindow(windowIndex, window, defaultPositionProjectionUs).apply { durationUs = outside(durationUs) }

            override fun getPeriod(
                periodIndex: Int,
                period: Period,
                setIds: Boolean,
            ): Period = super.getPeriod(periodIndex, period, setIds).apply { durationUs = outside(durationUs) }
        }

    private inner class Period(val inner: MediaPeriod) :
        MediaPeriod,
        MediaPeriod.Callback {
        private lateinit var callback: MediaPeriod.Callback

        override fun prepare(
            callback: MediaPeriod.Callback,
            positionUs: Long,
        ) {
            this.callback = callback
            inner.prepare(this, inside(positionUs))
        }

        override fun onPrepared(mediaPeriod: MediaPeriod) = callback.onPrepared(this)

        override fun onContinueLoadingRequested(source: MediaPeriod) = callback.onContinueLoadingRequested(this)

        override fun maybeThrowPrepareError() = inner.maybeThrowPrepareError()

        override fun getTrackGroups(): TrackGroupArray = inner.trackGroups

        override fun selectTracks(
            selections: Array<out ExoTrackSelection?>,
            mayRetainStreamFlags: BooleanArray,
            streams: Array<SampleStream?>,
            streamResetFlags: BooleanArray,
            positionUs: Long,
        ): Long {
            val own = Array(streams.size) { (streams[it] as Stream?)?.inner }
            val at = inner.selectTracks(selections, mayRetainStreamFlags, own, streamResetFlags, inside(positionUs))
            for (i in streams.indices) {
                val stream = own[i]
                streams[i] = if (stream == null) null else (streams[i] as Stream?)?.takeIf { it.inner === stream } ?: Stream(stream)
            }
            return outside(at)
        }

        override fun discardBuffer(
            positionUs: Long,
            toKeyframe: Boolean,
        ) = inner.discardBuffer(inside(positionUs), toKeyframe)

        override fun readDiscontinuity(): Long = outside(inner.readDiscontinuity())

        override fun setUsesStreamPrerollFlags() = inner.setUsesStreamPrerollFlags()

        override fun seekToUs(positionUs: Long): Long = outside(inner.seekToUs(inside(positionUs)))

        override fun getAdjustedSeekPositionUs(
            positionUs: Long,
            seekParameters: SeekParameters,
        ): Long = outside(inner.getAdjustedSeekPositionUs(inside(positionUs), seekParameters))

        override fun getBufferedPositionUs(): Long = outside(inner.bufferedPositionUs)

        override fun getNextLoadPositionUs(): Long = outside(inner.nextLoadPositionUs)

        override fun continueLoading(loadingInfo: LoadingInfo): Boolean =
            inner.continueLoading(loadingInfo.buildUpon().setPlaybackPositionUs(inside(loadingInfo.playbackPositionUs)).build())

        override fun isLoading(): Boolean = inner.isLoading

        override fun reevaluateBuffer(positionUs: Long) = inner.reevaluateBuffer(inside(positionUs))
    }

    private inner class Stream(val inner: SampleStream) : SampleStream {
        override fun isReady(): Boolean = inner.isReady

        override fun maybeThrowError() = inner.maybeThrowError()

        override fun readData(
            formatHolder: FormatHolder,
            buffer: DecoderInputBuffer,
            readFlags: Int,
        ): Int {
            val result = inner.readData(formatHolder, buffer, readFlags)
            if (result == C.RESULT_BUFFER_READ) buffer.timeUs = outside(buffer.timeUs)
            return result
        }

        override fun skipData(positionUs: Long): Int = inner.skipData(inside(positionUs))

        override fun getFlags(): Int = inner.flags
    }
}
