/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.analysis

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.extension.isVideo
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixSorter
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.network.applyAppNetwork
import com.maxrave.logger.Logger
import com.maxrave.media3.fork.automix.AutomixTest
import com.maxrave.media3.fork.automix.PreviewPlayer
import fork.analysis.PcmFile
import fork.analysis.SavedMixes
import fork.analysis.SavedTransitions
import fork.analysis.SungLyrics
import fork.analysis.UpcomingSongs
import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.Song

/** The song analyses on the phone: made ahead for the songs that play next, while "Mix on the beat" is on. */
internal class SongAnalyses(
    context: Context,
    private val scope: CoroutineScope,
    sources: MediaSource.Factory,
    private val settings: DataStoreManager,
    /** A song of the whole queue; asked on [scope]'s thread, which the queue belongs to. */
    private val inQueue: (String) -> GenericMediaItem?,
    private val toMedia3: (GenericMediaItem) -> MediaItem,
) : MixSorter {
    @Volatile
    var on = false
        private set

    private val items = ConcurrentHashMap<String, GenericMediaItem>()
    private val decoder = SongDecoder(context, sources)
    private val preview = PreviewPlayer(context)
    private val temporary = File(context.cacheDir, "song-analysis")

    private val songs by lazy {
        UpcomingSongs(
            kept = File(context.filesDir, "song-analysis"),
            temporary = temporary,
            client = OkHttpClient.Builder().applyAppNetwork().build(),
            app =
                object : UpcomingSongs.App {
                    override suspend fun decode(id: String, into: File) = decodeKnown(id, into)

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
        MixLibrary.instance = SavedMixes(File(context.filesDir, "mixes.json"))
        scope.launch {
            settings.automixV2.collect {
                val was = on
                on = it
                TransitionStudio.instance = if (it) transitions else null
                if (was && !it) want(emptyList())
            }
        }
    }

    /** Transitions are shown for the whole queue, [items] has only its next songs. */
    private suspend fun known(id: String): GenericMediaItem? = items[id] ?: withContext(scope.coroutineContext.minusKey(Job)) { inQueue(id) }

    private suspend fun decodeKnown(id: String, into: File): PcmFile? = known(id)?.let { decoder.decode(toMedia3(it), into) }

    /** The songs playing now and next; called at every position update. */
    fun want(next: List<GenericMediaItem>) {
        next.forEach { items[it.mediaId] = it }
        val ids = next.map { it.mediaId }
        items.keys.retainAll(ids.toSet())
        songs.want(ids)
    }

    val count: Int get() = if (on) songs.changes.value else 0

    suspend fun get(id: String): ForkV2Analysis? = AutomixTest.analysis(id) ?: if (on) songs.get(id)?.also { learnLyrics(id) } else null

    /** A video's sound often isn't the song's own, whose times the lyrics have. */
    private suspend fun learnLyrics(id: String) {
        val item = known(id)?.takeUnless { it.isVideo() } ?: return
        SungLyrics.learn(id, item.metadata.title.orEmpty(), item.metadata.artist.orEmpty())
    }

    val ahead: Int get() = songs.ahead

    override suspend fun order(before: String?, ids: List<String>): List<Int>? = if (on) songs.order(before, ids) else null

    private companion object {
        const val TAG = "SongAnalysis"
    }
}
