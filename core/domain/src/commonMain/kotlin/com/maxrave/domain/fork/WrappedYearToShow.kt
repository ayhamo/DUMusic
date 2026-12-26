/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime

/** Days with music before Wrapped says anything about a year. */
const val WRAPPED_DAYS = 30

/** The whole of [year]. Plays are stored to the millisecond. */
fun wrappedRange(year: Int): Pair<LocalDateTime, LocalDateTime> =
    LocalDate(year, 1, 1).atTime(0, 0) to LocalDate(year, 12, 31).atTime(23, 59, 59, 999_000_000)

/**
 * The year Wrapped shows on [today], the listener's own date: this year once it has enough days with music,
 * until then last year. When neither has enough it is this year, whose progress the page then shows.
 * [activeDays] is asked for last year only when this year falls short.
 */
suspend fun wrappedYearToShow(
    today: LocalDate,
    activeDays: suspend (year: Int) -> Int,
): Int {
    val thisYear = today.year
    val lastYear = thisYear - 1
    return when {
        activeDays(thisYear) >= WRAPPED_DAYS -> thisYear
        activeDays(lastYear) >= WRAPPED_DAYS -> lastYear
        else -> thisYear
    }
}
