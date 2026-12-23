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
package org.simpmusic.fork.addonplay.save

import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.SaveFailure
import com.maxrave.domain.fork.addons.SavingSong
import com.maxrave.domain.fork.addons.SongToSave
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.simpmusic.fork.addonplay.files.stoppable
import org.simpmusic.fork.addonplay.play.CopyFinder
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.pick.Quality
import org.simpmusic.fork.addons.resolve.AddonOptions
import java.io.EOFException
import java.io.File
import java.io.IOException

/**
 * Finds a lossless copy that is the same recording, loads it, and puts it into the user's folder with its tags. The
 * file is made in [work] first, so the folder never holds a half one.
 */
internal class SongSaver(
    private val book: AddonBook,
    private val finder: () -> CopyFinder?,
    private val copies: () -> OkHttpClient,
    private val covers: OkHttpClient,
    private val work: File,
    private val isMetered: () -> Boolean,
    private val scope: CoroutineScope,
) : AddonDownloads {
    override val offered: StateFlow<Boolean> = book.active.map { all -> all.any { it.downloads } }.stateIn(scope, SharingStarted.Eagerly, false)

    private val _state = MutableStateFlow<SavingSong?>(null)
    override val state: StateFlow<SavingSong?> = _state.asStateFlow()
    private var job: Job? = null

    /** What a killed app left. */
    private val cleaned = scope.launch(Dispatchers.IO) { work.deleteRecursively() }

    override fun save(song: SongToSave) {
        if (job?.isActive == true) return
        val asked = _state.value == SavingSong.AskMobileData(song.videoId)
        if (!asked && isMetered()) {
            _state.value = SavingSong.AskMobileData(song.videoId)
            return
        }
        _state.value = SavingSong.Looking(song.videoId)
        job = scope.launch(Dispatchers.IO) {
            _state.value = try {
                run(song)
            } catch (e: CancellationException) {
                _state.value = null
                throw e
            } catch (e: DiskTrouble) {
                failed(song, SaveFailure.DISK, e.cause)
            } catch (e: BrokenFile) {
                failed(song, SaveFailure.NO_LOSSLESS_COPY, e)
            } catch (e: IOException) {
                failed(song, SaveFailure.NETWORK, e)
            } catch (e: Exception) {
                // A file that isn't built the way it says.
                failed(song, SaveFailure.NO_LOSSLESS_COPY, e)
            }
        }
    }

    override fun cancel() {
        job?.cancel()
    }

    /** Only the kind of trouble is written down: its message could hold an address. */
    private fun failed(song: SongToSave, why: SaveFailure, e: Throwable?): SavingSong {
        Logger.w("Addons", "${song.videoId} wasn't saved: $why ${e?.javaClass?.simpleName.orEmpty()}")
        return SavingSong.Failed(song.videoId, why)
    }

    private suspend fun run(song: SongToSave): SavingSong {
        val addons = book.active.value.filter { it.downloads }.map { it.addon }
        val options = AddonOptions(slackSec = SLACK_SEC, atmos = book.atmos.value, forDownload = true, minRank = Quality.LOSSLESS)
        val wanted = Song(song.videoId, song.title, song.artists.joinToString(", "), song.durationSec, song.album)
        val found = finder()?.find(addons, wanted, options)
        val ready = found?.ready ?: return SavingSong.Failed(song.videoId, if (found?.limited == true) SaveFailure.LIMIT_REACHED else SaveFailure.NO_LOSSLESS_COPY)

        cleaned.join()
        val raw = File(work, "raw")
        val sound = File(work, "sound")
        val tagged = File(work, "tagged")
        try {
            disk { work.mkdirs() }
            _state.value = SavingSong.Loading(song.videoId, null)
            CopyFetch(copies()).load(ready.copy, raw) { percent -> _state.value = SavingSong.Loading(song.videoId, percent) }
            val tags = FileTags.of(song, song.coverUrl?.let { cover(it) })
            val name = disk {
                val file = if (FlacFromMp4.isOne(raw)) sound.also { FlacFromMp4.take(raw, it) } else raw
                val ending = tag(file, tagged, tags)
                place(if (ending == WAV) file else tagged, File(song.folder), nameOf(song), ending)
            }
            Logger.i("Addons", "${song.videoId} saved from $ready")
            return SavingSong.Done(song.videoId, name)
        } finally {
            work.deleteRecursively()
        }
    }

    /** @return the file's ending. A WAV has no agreed place for a cover or lyrics, so it stays as it is. */
    private fun tag(from: File, to: File, tags: FileTags): String {
        val head = from.inputStream().use { input -> ByteArray(12).also { input.read(it) } }.let { String(it, Charsets.ISO_8859_1) }
        return when {
            head.startsWith("RIFF") && head.endsWith("WAVE") -> WAV
            head.startsWith("ftyp", 4) || head.startsWith("styp", 4) -> "m4a".also { Mp4Tagger.tag(from, to, tags) }
            else -> "flac".also { FlacFile.tag(from, to, tags) }
        }
    }

    /** Never over a file that is there. */
    private fun place(file: File, folder: File, name: String, ending: String): String {
        folder.mkdirs()
        val target = generateSequence(1) { it + 1 }.map { File(folder, if (it == 1) "$name.$ending" else "$name ($it).$ending") }.first { !it.exists() }
        try {
            file.copyTo(target)
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return target.name
    }

    /** Without it the file is still worth having. */
    private suspend fun cover(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            covers.stoppable { client ->
                client.newCall(Request.Builder().url(url.replace(SMALL, "=w1000-h1000-l90-rj")).build()).execute().use { response ->
                    response.body.takeIf { response.isSuccessful && (it.contentLength() < MOST_COVER) }?.bytes()?.takeIf { it.isJpeg() || it.isPng() }
                }
            }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private class DiskTrouble(cause: Throwable) : Exception(cause)

    private inline fun <T> disk(block: () -> T): T = try {
        block()
    } catch (e: BrokenFile) {
        throw e
    } catch (e: EOFException) {
        throw BrokenFile("the file ends too early")
    } catch (e: IOException) {
        throw DiskTrouble(e)
    } catch (e: SecurityException) {
        throw DiskTrouble(e)
    }

    internal companion object {
        /** Closer than for playing: a file is kept. */
        private const val SLACK_SEC = 2.0
        private const val WAV = "wav"
        private const val MOST_NAME = 150

        /** Android and Linux take 255, with the number and the ending. */
        private const val MOST_NAME_BYTES = 240
        private const val MOST_COVER = 8L * 1024 * 1024
        private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        /** The size YouTube Music writes into a cover's address. */
        private val SMALL = Regex("=w\\d+-h\\d+.*$")

        /** Without its ending. */
        fun nameOf(song: SongToSave): String =
            cut(listOf(song.artists.joinToString(", "), song.title).filter { it.isNotBlank() }.joinToString(" - ").replace(UNSAFE, "_").trim(' ', '.'))
                .ifBlank { song.videoId }

        /** Whole characters only: an emoji is two of Kotlin's. */
        private fun cut(name: String): String {
            var end = 0
            var bytes = 0
            while (end < minOf(name.length, MOST_NAME)) {
                val next = end + Character.charCount(name.codePointAt(end))
                bytes += name.substring(end, next).toByteArray().size
                if (bytes > MOST_NAME_BYTES) break
                end = next
            }
            return name.substring(0, end)
        }
    }
}
