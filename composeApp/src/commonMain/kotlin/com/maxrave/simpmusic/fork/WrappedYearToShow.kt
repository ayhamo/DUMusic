/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.simpmusic.viewModel.WrappedYear
import kotlinx.datetime.LocalDate

/**
 * The year Wrapped shows on [today], the listener's own date: this year once it has enough days with music,
 * until then last year. When neither has enough it is this year, whose progress the page then shows.
 * [activeDays] is asked for last year only when this year falls short.
 */
internal inline fun wrappedYearToShow(
    today: LocalDate,
    activeDays: (year: Int) -> Int,
): Int {
    val thisYear = today.year
    val lastYear = thisYear - 1
    return when {
        activeDays(thisYear) >= WrappedYear.REQUIRED_ACTIVE_DAYS -> thisYear
        activeDays(lastYear) >= WrappedYear.REQUIRED_ACTIVE_DAYS -> lastYear
        else -> thisYear
    }
}
