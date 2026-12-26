/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class WrappedYearToShowTest {
    private fun shown(
        today: LocalDate,
        vararg days: Pair<Int, Int>,
    ) = runBlocking { wrappedYearToShow(today) { year -> days.toMap()[year] ?: 0 } }

    @Test
    fun lastYearStaysInJanuary() {
        assertEquals(2026, shown(LocalDate(2027, 1, 1), 2026 to 200))
        assertEquals(2026, shown(LocalDate(2027, 1, 20), 2026 to 200, 2027 to 20))
    }

    @Test
    fun oneDayShortIsStillLastYear() = assertEquals(2026, shown(LocalDate(2027, 1, 31), 2026 to 200, 2027 to 29))

    @Test
    fun exactlyEnoughDaysIsTheNewYear() = assertEquals(2027, shown(LocalDate(2027, 1, 30), 2026 to 200, 2027 to 30))

    @Test
    fun lastYearNeedsEnoughDaysToo() {
        assertEquals(2027, shown(LocalDate(2027, 1, 5), 2026 to 29, 2027 to 5))
        assertEquals(2026, shown(LocalDate(2027, 1, 5), 2026 to 30, 2027 to 5))
    }

    @Test
    fun olderYearsNeverComeBack() = assertEquals(2027, shown(LocalDate(2027, 1, 5), 2025 to 300))

    @Test
    fun theYearChangesWithTheListenersOwnClock() {
        // 1 January 08:30 in Tokyo, still 31 December in New York.
        val instant = Instant.parse("2026-12-31T23:30:00Z")
        val days = arrayOf(2025 to 100, 2026 to 200)

        fun shownIn(zone: String) = shown(instant.toLocalDateTime(TimeZone.of(zone)).date, *days)
        assertEquals(2026, shownIn("Asia/Tokyo"))
        assertEquals(2026, shownIn("America/New_York"))

        // With too little in 2026, New York still has 2025 to show and Tokyo starts 2027.
        fun shownAfterAQuietYear(zone: String) =
            shown(instant.toLocalDateTime(TimeZone.of(zone)).date, 2025 to 100, 2026 to 10)
        assertEquals(2027, shownAfterAQuietYear("Asia/Tokyo"))
        assertEquals(2025, shownAfterAQuietYear("America/New_York"))
    }

    @Test
    fun lastYearIsNotCountedWhenThisYearIsEnough() = runBlocking {
        val asked = mutableListOf<Int>()
        wrappedYearToShow(LocalDate(2026, 12, 26)) { year ->
            asked += year
            300
        }
        assertEquals(listOf(2026), asked)
    }
}
