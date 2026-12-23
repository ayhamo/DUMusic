package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.fork.OwnLyrics
import com.maxrave.domain.fork.OwnMusicLink
import com.maxrave.domain.fork.OwnRadioPart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnPlaysTest {
    private class Told : OwnMusicLink {
        val news = mutableListOf<String>()

        override fun start() {
            news += "start"
        }

        override suspend fun heart(song: String): Boolean? = null

        override suspend fun setHeart(
            song: String,
            liked: Boolean,
        ) = Unit

        override fun playing(song: String) {
            news += "playing $song"
        }

        override fun heard(
            song: String,
            startedAtMs: Long,
        ) {
            news += "heard $song at $startedAtMs"
        }

        override suspend fun lyrics(song: String): OwnLyrics? = null

        override suspend fun startRadio(song: String): OwnRadioPart? = null

        override suspend fun playOn(song: String): OwnRadioPart? = null

        override suspend fun moreRadio(
            song: String,
            next: String,
        ): OwnRadioPart? = null
    }

    private fun song(id: String) =
        SongEntity(
            videoId = id,
            duration = "1:40",
            durationSeconds = 100,
            isAvailable = true,
            isExplicit = false,
            likeStatus = "INDIFFERENT",
            title = "T",
            videoType = "",
            category = null,
            resultType = null,
        )

    @Test
    fun `a fifth of the song is a play as in SimpMusic's statistics`() {
        assertFalse(isHeard(19_999, 100))
        assertTrue(isHeard(20_000, 100))
        assertFalse(isHeard(20_000, 0))
    }

    @Test
    fun `only own songs are told of and each play once`() {
        val told = Told()
        val plays = OwnPlays(CoroutineScope(Dispatchers.Unconfined), { told }, { null }, { 1_000_000 })
        plays.onProgress("dQw4w9WgXcQ")
        plays.onListenEnded(song("dQw4w9WgXcQ"), 90_000)
        plays.onProgress("own:radio:nd:1")
        plays.onListenEnded(song("own:radio:nd:1"), 90_000)
        plays.onProgress(OWN)
        plays.onProgress(OWN)
        plays.onListenEnded(song(OWN), 90_000)
        plays.onProgress(OWN)
        plays.onListenEnded(song(OWN), 5_000)
        assertEquals(listOf("start", "playing $OWN", "heard $OWN at 910000", "playing $OWN"), told.news)
    }

    private companion object {
        const val OWN = "own:song:nd:1"
    }
}
