package com.maxrave.domain.fork

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What an internet radio station says it plays right now. */
data class StationTitle(
    val stationId: String,
    val title: String,
)

object StationTitles {
    private val latest = MutableStateFlow<StationTitle?>(null)

    val now: StateFlow<StationTitle?> = latest.asStateFlow()

    fun of(stationId: String?): String? = latest.value?.takeIf { it.stationId == stationId }?.title

    /** A blank [title] means that the station stopped saying. */
    fun tell(
        stationId: String,
        title: String,
    ) {
        latest.value = title.trim().takeIf { it.isNotEmpty() }?.let { StationTitle(stationId, it) }
    }
}
