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
package org.simpmusic.lyrics.fork

import org.simpmusic.lyrics.domain.Lyrics
import org.simpmusic.lyrics.parser.TimedPiece
import org.simpmusic.lyrics.parser.toRichSyncWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class WordTimingCheckTest {
    private fun line(
        start: Long,
        end: Long,
        vararg words: Long,
    ) = Lyrics.LyricsX.Line(
        endTimeMs = end.toString(),
        startTimeMs = start.toString(),
        words = words.mapIndexed { index, at -> TimedPiece(at, "w$index ") }.toRichSyncWords(),
    )

    private fun lyrics(lines: List<Lyrics.LyricsX.Line>) = Lyrics(Lyrics.LyricsX(lines, "RICH_SYNCED"), id = "7")

    private fun good(start: Long) = line(start, start + 2_000, start, start + 180, start + 700, start + 1_300)

    private fun assertKept(lyrics: Lyrics) = assertSame(lyrics, lyrics.withCheckedWordTiming())

    private fun assertFallsBack(lyrics: Lyrics) {
        val checked = lyrics.withCheckedWordTiming()
        assertEquals("LINE_SYNCED", checked.lyrics?.syncType)
        assertEquals("7", checked.id)
        assertEquals(lyrics.lyrics?.lines?.map { it.startTimeMs }, checked.lyrics?.lines?.map { it.startTimeMs })
        assertEquals("w0 w1 w2", checked.lyrics?.lines?.first()?.words?.take(8))
    }

    @Test
    fun sungWordsAreKept() = assertKept(lyrics(List(10) { good(it * 3_000L) }))

    @Test
    fun aFewBadLinesAreKept() = assertKept(lyrics(List(8) { good(it * 3_000L) } + List(2) { line(30_000, 32_000, 40_000, 41_000, 42_500) }))

    @Test
    fun wordsOutsideTheirLineFallBack() =
        assertFallsBack(lyrics(List(7) { good(it * 3_000L) } + List(3) { line(30_000, 32_000, 40_000, 41_000, 42_500) }))

    @Test
    fun wordsOutOfOrderFallBack() = assertFallsBack(lyrics(List(4) { line(1_000, 5_000, 1_000, 3_000, 2_000, 4_000, 3_500) }))

    @Test
    fun aBackgroundVoiceAfterTheLineIsKept() = assertKept(lyrics(List(6) { line(1_000, 5_000, 1_000, 2_100, 3_000, 1_500, 2_700) }))

    @Test
    fun timeSharedOutEvenlyFallsBack() {
        assertFallsBack(lyrics(List(5) { line(it * 3_000L, it * 3_000L + 1_500, it * 3_000L, it * 3_000L + 333, it * 3_000L + 666, it * 3_000L + 1_000) }))
        // Three words and the end of the line.
        assertFallsBack(lyrics(List(3) { line(0, 1_500, 0, 500, 1_000) }))
    }

    @Test
    fun evenShortLinesProveNothing() {
        assertKept(lyrics(List(9) { line(0, 1_000, 0, 500) }))
        // The end is unknown ("0"), so two gaps are all there is.
        assertKept(lyrics(List(9) { line(1_000, 0, 1_000, 1_500, 2_000) }))
        assertKept(lyrics(List(2) { line(0, 2_000, 0, 500, 1_000, 1_500) }))
    }

    @Test
    fun lineSyncedLyricsAreLeftAlone() = assertKept(Lyrics(Lyrics.LyricsX(listOf(line(0, 1, 9_000, 1_000)), "LINE_SYNCED")))

    @Test
    fun scriptsWithoutSpacesStayWithoutThem() {
        val words = listOf(TimedPiece(0, "空"), TimedPiece(500, "と"), TimedPiece(1_000, "海 "), TimedPiece(1_500, "yeah")).toRichSyncWords()
        val lines = List(3) { Lyrics.LyricsX.Line(endTimeMs = "2000", startTimeMs = "0", words = words) }
        assertEquals("空と海 yeah", lyrics(lines).withCheckedWordTiming().lyrics?.lines?.first()?.words)
    }
}
