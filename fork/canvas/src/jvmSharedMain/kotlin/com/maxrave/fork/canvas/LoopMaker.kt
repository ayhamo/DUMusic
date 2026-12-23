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
package com.maxrave.fork.canvas

import com.maxrave.domain.fork.ClipFraming
import com.maxrave.logger.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Finds a good loop in a song's own music video and keeps it in [folder]. Only the few seconds shown are fetched, and
 * they are never re-encoded.
 */
class LoopMaker(
    folder: File,
    client: OkHttpClient,
    private val reader: PictureReader,
) : VideoLoops {
    private val files = LoopFiles(folder)
    private val youTube = YouTubeVideos(client)
    private val oneAtATime = Mutex()
    private val curves = SavedCurves()

    override suspend fun saved(
        songId: String,
        choice: SongChoice,
    ): VideoLoop? = runInterruptible(Dispatchers.IO) { files.load(songId, choice) }

    override suspend fun find(
        song: LoopSong,
        choice: SongChoice,
        onlyPicked: Boolean,
    ): VideoLoop? =
        oneAtATime.withLock {
            runInterruptible(Dispatchers.IO) {
                files.load(song.id, choice) ?: search(song, choice, onlyPicked)
            }
        }

    override suspend fun videos(
        song: LoopSong,
        rejected: Set<String>,
    ): List<VideoHit> =
        runInterruptible(Dispatchers.IO) {
            val artist = VideoMatch.artists(song.artist).firstOrNull().orEmpty()
            videoChoices(youTube.search("${song.title} $artist".trim()), rejected) { it.id }
        }

    override suspend fun mostReplayedMs(
        videoId: String,
        durationMs: Long,
    ): Long? = runInterruptible(Dispatchers.IO) { mostReplayedMs(curve(videoId), durationMs) }

    override suspend fun forget(
        songId: String,
        videoId: String,
    ) = runInterruptible(Dispatchers.IO) { files.forget(songId, videoId) }

    override suspend fun size(): Long = runInterruptible(Dispatchers.IO) { files.size() }

    override suspend fun trim(
        maxBytes: Long,
        keep: String?,
    ) = runInterruptible(Dispatchers.IO) { files.trim(maxBytes, keep) }

    private fun search(
        song: LoopSong,
        choice: SongChoice,
        onlyPicked: Boolean,
    ): VideoLoop? {
        val search = VideoSearch(song, choice.rejected, youTube::search)
        val pickedId = choice.partVideo ?: choice.video
        val found =
            findClip(
                songTitle = song.title,
                isSong = true,
                picked = pickedId?.takeIf { it !in choice.rejected }?.let { VideoHit(it, "", "", 0) },
                onlyPicked = onlyPicked,
                first = search::first,
                others = search::others,
                lyricVideo = search::lyricVideo,
            ) { video, own -> cutLoop(song, choice, video, own) }
        Logger.d(TAG, "${song.id}: ${found.videoId?.let { "a loop from $it" } ?: "no loop, ${found.why}"}")
        return if (found.value == null) null else files.load(song.id, choice)
    }

    private fun curve(videoId: String) = curves.get(videoId) { youTube.mostReplayed(videoId) }

    private fun refused(why: VideoGate.Refusal) = Gated.Refused(why)

    /** One video through the gate and, if it passes, cut and saved. */
    private fun cutLoop(
        song: LoopSong,
        choice: SongChoice,
        hit: VideoHit,
        own: Boolean,
    ): Gated<Unit> {
        if (!own && !VideoGate.official(hit.type ?: youTube.type(hit.id))) return refused(VideoGate.Refusal.NOT_OFFICIAL)
        val video = youTube.video(hit.id)
        if (!own && VideoGate.titleSays(song.title, video.title ?: hit.title)) return refused(VideoGate.Refusal.TITLE)
        // Being taken for a bot says nothing about the video, so the song is asked again later.
        if (video.status == null || (video.status != "OK" && video.reason.contains("bot", ignoreCase = true))) throw IOException("no answer: ${video.reason}")
        if (!VideoGate.playable(video.status, video.isPrivate, video.isLive, video.isLiveContent, video.lengthSec.toLong())) {
            return refused(VideoGate.Refusal.RESTRICTED)
        }
        val stream = video.stream(LOOP_HEIGHT) ?: return refused(VideoGate.Refusal.NO_STREAM)
        val lengthMs = (video.lengthSec * 1000).roundToLong()
        if (lengthMs < WINDOW_MS) return refused(VideoGate.Refusal.NO_STREAM)

        val judged = judge(song, hit.id, video.storyboard, lengthMs) ?: return refused(VideoGate.Refusal.STILL)
        val chosen = choice.partMs?.takeIf { choice.partVideo == hit.id }
        val parts = (listOfNotNull(chosen) + judged.startMs + judged.others).distinct()
        val small = video.stream(SMALL_HEIGHT)

        // A part that flashes gives way to the next one, once.
        for (part in parts.take(2)) {
            val startMs = part.coerceIn(0, lengthMs - WINDOW_MS)
            val endSec = small?.let { endOf(it, startMs / 1000.0) } ?: ((startMs + WINDOW_MS) / 1000.0)
            if (endSec == FLASHES) continue
            files.save(
                songId = song.id,
                choice = choice,
                clip = cut(stream, startMs / 1000.0, endSec).bytes,
                videoId = hit.id,
                startMs = part,
                others = parts.filter { abs(it - part) >= PARTS_APART_MS }.take(OTHER_PARTS),
                framing = ClipFraming(judged.cropX, judged.bars[0], judged.bars[1], judged.bars[2], judged.bars[3]),
            )
            return Gated.Pass(Unit)
        }
        return refused(VideoGate.Refusal.FLASHING)
    }

    /** The part to loop, or null for a still picture. Without preview pictures it is the middle of the video. */
    private fun judge(
        song: LoopSong,
        videoId: String,
        storyboard: String?,
        lengthMs: Long,
    ): StoryboardJudge.Loop? {
        val board = Storyboard.parse(storyboard, lengthMs)
        val frames = board?.let { optional("preview pictures") { frames(it) } }.orEmpty()
        if (board == null || frames.size < MIN_FRAMES) {
            val (start, end) = StoryboardJudge.noFrames(lengthMs)
            return StoryboardJudge.Loop(start, end, lengthMs)
        }
        if (StoryboardJudge.still(frames, StoryboardJudge.bars(frames))) return null
        val peak = optional("most replayed part") { mostReplayedMs(curve(videoId), lengthMs) }
        return StoryboardJudge.judge(frames, board.intervalMs, lengthMs, peak, song.chorusMs)
    }

    private fun frames(board: Storyboard): List<IntArray> {
        val frames = ArrayList<IntArray>()
        for (index in 0 until minOf(board.sheets, MAX_SHEETS)) {
            val sheet = reader.picture(youTube.picture(board.sheet(index))) ?: break
            frames += board.frames(index, sheet)
        }
        return frames
    }

    /** Where the loop ends in the video, from a small copy's real frames. Null when they can't be read, [FLASHES] when it can't be shown. */
    private fun endOf(
        small: LoopStream,
        startSec: Double,
    ): Double? =
        optional("real frames") {
            val clip = cut(small, startSec, startSec + WINDOW_MS / 1000.0 + 2)
            val frames = files.temporary(clip.bytes, reader::frames)
            val count = minOf(frames.size, clip.frameTimesMs.size)
            if (count < MIN_REAL_FRAMES) return@optional null
            val times = clip.frameTimesMs.copyOf(count)
            val step = times.last() / (count - 1)
            val endMs = LoopEnd.end(frames.take(count), times, times.last() + step)
            if (endMs < 0) FLASHES else clip.startSec + endMs / 1000.0
        }

    private fun cut(
        stream: LoopStream,
        startSec: Double,
        endSec: Double,
    ): CutClip {
        val head = youTube.part(stream, 0, stream.indexEnd)
        val index = DashIndex.parse(head, stream.indexStart.toInt()) ?: throw IOException("no index")
        val range = index.range(startSec, endSec, stream.indexEnd + 1) ?: throw IOException("no such part")
        if (stream.headerEnd >= head.size) throw IOException("no header")
        return Mp4Cutter.cut(head.copyOf(stream.headerEnd.toInt() + 1), youTube.part(stream, range.from, range.to), startSec, endSec)
    }

    /** Things a loop can be made without. An interruption is a cancelled search, not a failure. */
    private fun <T> optional(
        what: String,
        read: () -> T?,
    ): T? =
        try {
            read()
        } catch (e: Exception) {
            if (e is InterruptedException || e is java.io.InterruptedIOException || Thread.currentThread().isInterrupted) throw e
            Logger.w(TAG, "$what not read: ${e.message}")
            null
        }

    private companion object {
        const val TAG = "VideoLoops"
        const val LOOP_HEIGHT = 720
        const val SMALL_HEIGHT = 240
        const val MIN_FRAMES = 8
        const val MIN_REAL_FRAMES = 10
        const val MAX_SHEETS = 40
        const val PARTS_APART_MS = 15_000L
        const val OTHER_PARTS = 4
        const val FLASHES = -1.0
    }
}
