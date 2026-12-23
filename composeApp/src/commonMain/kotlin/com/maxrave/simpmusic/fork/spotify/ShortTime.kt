package com.maxrave.simpmusic.fork.spotify

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** "2026-12-23 16:05", in the device's time zone. */
internal fun shortTime(ms: Long): String {
    val time = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${time.date} ${two(time.hour)}:${two(time.minute)}"
}

private fun two(number: Int) = number.toString().padStart(2, '0')
