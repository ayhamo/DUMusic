/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.analysis

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.extension.isVideo
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.domain.fork.KnownIsrcs
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixOrder
import com.maxrave.domain.fork.MixSorter
import com.maxrave.domain.fork.MusicEnd
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.fork.WholeQueue
import com.maxrave.domain.fork.automixOn
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.network.applyAppNetwork
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.fork.automix.PreviewPlayer
import fork.analysis.AnalysisWatch
import fork.analysis.PcmFile
import fork.analysis.SavedMixes
import fork.analysis.SavedTransitions
import fork.analysis.SungLyrics
import fork.analysis.UpcomingSongs
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Transition
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.addons.Song

/** The song analyses on the PC: made ahead for the songs that play next, while "Mix on the beat" is on. */
internal class SongAnalyses(
    private val scope: CoroutineScope,
    private val settings: DataStoreManager,
    private val audioUrl: suspend (GenericMediaItem) -> String?,
    private val preview: PreviewPlayer,
    /** A song of the whole queue; asked on [scope]'s thread, which the queue belongs to. */
    private val inQueue: (String) -> GenericMediaItem?,
    /** As [SavedTransitions.App] has them; both asked on [scope]'s thread. */
    private val warmMix: (SongPair?) -> Unit,
    private val prepareMix: suspend (SongPair, ForkV2Transition) -> Boolean,
) : MixSorter {
    @Volatile
    var on = false
        private set

    private val kept = File(System.getProperty("user.home"), ".simpmusic/song-analysis")
    val temporary = File(kept, "temporary")
    private val items = ConcurrentHashMap<String, GenericMediaItem>()

    /** The songs of the last analysis of the whole queue; some may not be in the player's queue yet. */
    @Volatile
    private var whole = emptyMap<String, GenericMediaItem>()
    private val wholeQueue by lazy { GlobalContext.get().run { WholeQueue(get(), get(), get()) } }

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
                        val about = known(id)?.metadata ?: return null
                        return Song(id, about.title.orEmpty(), about.artist.orEmpty(), durationSec, about.albumTitle, isrc = KnownIsrcs.of(id))
                    }

                    override suspend fun wholeQueue(): List<String> {
                        val all = onPlayer { wholeQueue.songs() }
                        whole = all.associateBy { it.mediaId }
                        return all.map { it.mediaId }
                    }

                    override val mixing get() = wholeQueue.mixing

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
                    override val floats get() = true

                    override suspend fun analysis(id: String) = get(id)

                    override suspend fun decode(id: String, into: File) = decodeKnown(id, into)

                    override suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) = preview.play(file, speed, startSec, endSec, at)

                    override suspend fun ready(pair: SongPair, mix: ForkV2Transition) = onPlayer { prepareMix(pair, mix) }

                    override fun warm(pair: SongPair?) {
                        scope.launch { warmMix(pair) }
                    }
                },
        )
    }

    init {
        BestMix.sorter = this
        MixLibrary.instance = SavedMixes(File(System.getProperty("user.home"), ".simpmusic/mixes.json")) { id -> if (on) songs.tempoAtEnd(id) else null }
        scope.launch {
            settings.automixV2.collect {
                val was = on
                on = it
                TransitionStudio.instance = if (it) transitions else null
                if (was && !it) want(emptyList())
            }
        }
        // also when only the crossfade it goes by is switched off
        scope.launch {
            settings.automixOn.collect {
                MusicEnd.automixOn = it
                if (!it) AnalysisWatch.current.value?.analyseQueue(false)
            }
        }
    }

    suspend fun decode(item: GenericMediaItem, into: File): PcmFile? = audioUrl(item)?.let { MpvSongDecoder.decode(it, into) }

    /** Transitions are shown for the whole queue, [items] has only its next songs. */
    private suspend fun known(id: String): GenericMediaItem? = items[id] ?: whole[id] ?: onPlayer { inQueue(id) }

    private suspend fun <T> onPlayer(what: suspend () -> T): T = withContext(scope.coroutineContext.minusKey(Job)) { what() }

    private suspend fun decodeKnown(id: String, into: File): PcmFile? = known(id)?.let { decode(it, into) }

    /** The songs playing now and next; called at every position update. */
    fun want(next: List<GenericMediaItem>) {
        next.forEach { item ->
            if (items.put(item.mediaId, item) == null && !item.isVideo()) scope.launch { SavedLyrics.fetch?.invoke(item.mediaId, item.metadata.title.orEmpty(), item.metadata.artist.orEmpty()) } // while the song is analysed
        }
        val ids = next.map { it.mediaId }
        items.keys.retainAll(ids.toSet())
        songs.want(ids)
    }

    val count: Int get() = if (on) songs.changes.value else 0

    private suspend fun get(id: String, fetch: Boolean = false): ForkV2Analysis? = if (on) songs.get(id)?.also { learnLyrics(id, fetch) } else null

    /** As [get], for the plan that is played: it waits for lyrics that are being fetched. */
    suspend fun forPlan(id: String): ForkV2Analysis? = get(id, fetch = true)

    /** A video's sound often isn't the song's own, whose times the lyrics have. */
    private suspend fun learnLyrics(id: String, fetch: Boolean) {
        val item = known(id)?.takeUnless { it.isVideo() } ?: return
        SungLyrics.learn(id, item.metadata.title.orEmpty(), item.metadata.artist.orEmpty(), fetch)
    }

    val ahead: Int get() = songs.ahead

    override suspend fun order(before: String?, ids: List<String>): MixOrder? = if (on) songs.order(before, ids) else null

    private companion object {
        const val TAG = "SongAnalysis"
    }
}
