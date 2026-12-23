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
package com.simpmusic.media_jvm.fork.analysis

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.extension.isVideo
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixSorter
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.network.applyAppNetwork
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.fork.automix.PreviewPlayer
import fork.analysis.PcmFile
import fork.analysis.SavedMixes
import fork.analysis.SavedTransitions
import fork.analysis.SungLyrics
import fork.analysis.UpcomingSongs
import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.Song

/** The song analyses on the PC: made ahead for the songs that play next, while "Mix on the beat" is on. */
internal class SongAnalyses(
    private val scope: CoroutineScope,
    private val settings: DataStoreManager,
    private val audioUrl: suspend (GenericMediaItem) -> String?,
    private val preview: PreviewPlayer,
) : MixSorter {
    @Volatile
    var on = false
        private set

    private val kept = File(System.getProperty("user.home"), ".simpmusic/song-analysis")
    val temporary = File(kept, "temporary")
    private val items = ConcurrentHashMap<String, GenericMediaItem>()

    private val songs by lazy {
        UpcomingSongs(
            kept = kept,
            temporary = temporary,
            client = OkHttpClient.Builder().applyAppNetwork().build(),
            app =
                object : UpcomingSongs.App {
                    override suspend fun decode(id: String, into: File): PcmFile? {
                        OnnxFiles.keepIn(File(kept, "onnxruntime")) // here: off the player's thread, and always before the first model
                        return decodeKnown(id, into)
                    }

                    override suspend fun aboutForApple(id: String, durationSec: Double): Song? {
                        if (!settings.automixAppleBeats.first()) return null
                        val about = items[id]?.metadata ?: return null
                        return Song(id, about.title.orEmpty(), about.artist.orEmpty(), durationSec, about.albumTitle)
                    }

                    override fun log(line: String) = Logger.i(TAG, line)
                },
        )
    }

    /** Shows and changes the transitions; there while the switch is on. */
    private val transitions by lazy {
        SavedTransitions(
            scope = scope,
            analysed = songs.changes,
            temporary = File(temporary, "preview"),
            app =
                object : SavedTransitions.App {
                    override suspend fun analysis(id: String) = get(id)

                    override suspend fun decode(id: String, into: File) = decodeKnown(id, into)

                    override suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) = preview.play(file, speed, startSec, endSec, at)
                },
        )
    }

    init {
        BestMix.sorter = this
        MixLibrary.instance = SavedMixes(File(System.getProperty("user.home"), ".simpmusic/mixes.json"))
        scope.launch {
            settings.automixV2.collect {
                val was = on
                on = it
                TransitionStudio.instance = if (it) transitions else null
                if (was && !it) want(emptyList())
            }
        }
    }

    suspend fun decode(item: GenericMediaItem, into: File): PcmFile? = audioUrl(item)?.let { MpvSongDecoder.decode(it, into) }

    private suspend fun decodeKnown(id: String, into: File): PcmFile? = items[id]?.let { decode(it, into) }

    /** The songs playing now and next; called at every position update. */
    fun want(next: List<GenericMediaItem>) {
        next.forEach { items[it.mediaId] = it }
        val ids = next.map { it.mediaId }
        items.keys.retainAll(ids.toSet())
        songs.want(ids)
    }

    val count: Int get() = if (on) songs.changes.value else 0

    suspend fun get(id: String): ForkV2Analysis? = if (on) songs.get(id)?.also { learnLyrics(id) } else null

    /** A video's sound often isn't the song's own, whose times the lyrics have. */
    private suspend fun learnLyrics(id: String) {
        val item = items[id]?.takeUnless { it.isVideo() } ?: return
        SungLyrics.learn(id, item.metadata.title.orEmpty(), item.metadata.artist.orEmpty())
    }

    val ahead: Int get() = songs.ahead

    override suspend fun order(before: String?, ids: List<String>): List<Int>? = if (on) songs.order(before, ids) else null

    private companion object {
        const val TAG = "SongAnalysis"
    }
}
