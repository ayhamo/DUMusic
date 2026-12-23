package com.maxrave.data.fork.own

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.fork.isOwnSong
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.fork.OwnMusicLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import kotlin.time.Clock

/** The user's servers, or null on iOS. */
internal fun ownMusicLink(): OwnMusicLink? = KoinPlatform.getKoinOrNull()?.getOrNull()

/** As much of a song as SimpMusic's own statistics want before they count it. */
private const val HEARD_PART = 0.2f

internal fun isHeard(
    positionMs: Long,
    durationSeconds: Int,
): Boolean = durationSeconds > 0 && positionMs / (durationSeconds * 1000f) >= HEARD_PART

/** Tells the servers of the user's own songs what plays and what was heard. */
internal class OwnPlays(
    scope: CoroutineScope,
    private val link: () -> OwnMusicLink? = ::ownMusicLink,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private var shown: String? = null

    init {
        scope.launch { link()?.start() }
    }

    /** Every few seconds while [mediaId] plays. */
    fun onProgress(mediaId: String?) {
        if (mediaId == shown) return
        shown = mediaId
        if (mediaId != null && isOwnSong(mediaId)) link()?.playing(mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO))
    }

    /** [song] played until [positionMs] and is over. */
    fun onListenEnded(
        song: SongEntity,
        positionMs: Long,
    ) {
        shown = null
        if (isOwnSong(song.videoId) && isHeard(positionMs, song.durationSeconds)) link()?.heard(song.videoId, now() - positionMs)
    }
}
