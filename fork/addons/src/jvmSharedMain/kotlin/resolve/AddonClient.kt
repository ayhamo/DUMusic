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
package org.simpmusic.fork.addons.resolve

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.limits.StreamLimiter
import org.simpmusic.fork.addons.match.SearchQueries
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.JsonGet
import org.simpmusic.fork.addons.net.SharedCalls
import org.simpmusic.fork.addons.pick.Picked
import org.simpmusic.fork.addons.pick.RowPicker
import org.simpmusic.fork.addons.protocol.AddonAddress
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.protocol.RequestParams
import org.simpmusic.fork.addons.protocol.SearchRow
import org.simpmusic.fork.addons.protocol.StreamAnswer
import org.simpmusic.fork.addons.protocol.objects

/** The three questions an addon is asked, their answers kept as the rulebook says (§6). */
internal class AddonClient(
    private val json: JsonGet,
    private val limiter: StreamLimiter,
    scope: CoroutineScope,
    now: () -> Long,
) {
    /** What an answer is kept by. [songId] only for forgetting one song's. */
    private data class Key(val base: String, val userAgent: String, val what: List<String>, val songId: String = "") {
        override fun equals(other: Any?) = other is Key && base == other.base && userAgent == other.userAgent && what == other.what

        override fun hashCode() = 31 * base.hashCode() + what.hashCode()

        /** The base holds the user's key. */
        override fun toString() = "Key"
    }

    private val manifests = SharedCalls<Key, Manifest>(scope, 10 * MINUTE, now)
    private val searches = SharedCalls<Key, List<JsonObject>>(scope, 10 * MINUTE, now)
    private val streams = SharedCalls<Key, StreamAnswer.Offer>(scope, 5 * MINUTE, now)

    /** One without a readable manifest was added because it answers a search, and is taken as it is. */
    suspend fun manifest(addon: Addon): Manifest = manifests.get(Key(addon.base, addon.userAgent, emptyList())) {
        try {
            val answer = json.get(addon, AddonAddress.endpoint(addon.base, listOf("manifest.json"), emptyList()))
            Manifest.read(answer) ?: Manifest.unpublished(addon.host)
        } catch (e: AddonFailure) {
            if (e.status == 404 || e.status in 200..299) Manifest.unpublished(addon.host) else throw e
        }
    }

    /**
     * The song's rows, from the first query that has a match.
     *
     * @param atmosWanted ask for Atmos mixes too. The queries then go on until a stereo row matches, so
     *   an Atmos one that fails has something behind it.
     */
    suspend fun search(addon: Addon, manifest: Manifest, song: Song, tier: Tier, atmosWanted: Boolean, slackSec: Double): Found {
        val rows = LinkedHashMap<String, SearchRow>()
        var stereo = RowPicker.pick(emptyList(), song, slackSec)
        var atmos = stereo
        for (query in SearchQueries.of(song)) {
            val answer = ask(addon, manifest, song, tier, atmosWanted, query)
            if (atmosWanted && atmos.open.isEmpty()) atmos = RowPicker.pick(answer, song, slackSec, atmos = true)
            answer.forEach { rows.putIfAbsent(it.id, it) }
            stereo = RowPicker.pick(answer, song, slackSec)
            if (stereo.open.isNotEmpty()) break
        }
        return Found(rows.size, stereo, atmos)
    }

    private suspend fun ask(addon: Addon, manifest: Manifest, song: Song, tier: Tier, atmos: Boolean, query: String): List<SearchRow> {
        val params = RequestParams.of(manifest, tier, addon.quality, atmos) +
            listOf("title" to song.title.trim(), "artist" to song.artist.trim()).filter { it.second.isNotEmpty() } + ("q" to query)
        val url = AddonAddress.endpoint(addon.base, listOf("search"), params)
        return searches.get(Key(addon.base, addon.userAgent, listOf(url), song.id)) { json.get(addon, url)["tracks"].objects() }
            .take(RowPicker.MAX_READ).map { SearchRow.read(it, manifest.limits.cachedMarker) }
    }

    /** Whether the addon answers a search at all, for one that publishes no manifest. */
    suspend fun answersSearch(addon: Addon) {
        json.get(addon, AddonAddress.endpoint(addon.base, listOf("search"), listOf("q" to "music")))
    }

    /** The file for [row]. Costs one of the addon's `/stream` requests, unless it was just asked. */
    suspend fun stream(addon: Addon, manifest: Manifest, song: Song, row: SearchRow, tier: Tier, atmosWanted: Boolean): StreamAnswer.Offer {
        val params = RequestParams.of(manifest, tier, addon.quality, row.atmos, sayStereo = atmosWanted && !row.atmos)
        val url = AddonAddress.endpoint(addon.base, listOf("stream", row.id), params)
        return try {
            streams.get(Key(addon.base, addon.userAgent, listOf(url), song.id)) { askStream(addon, manifest, row, url) }
        } catch (e: AddonFailure) {
            val direct = row.streamUrl?.takeIf { e.kind == AddonFailure.Kind.MISS && e.status == NOTHING } ?: throw e
            usable(StreamAnswer.read(JsonObject(mapOf("url" to JsonPrimitive(direct), "format" to JsonPrimitive(row.formatText))), atmosRow = row.atmos))
        }
    }

    private suspend fun askStream(addon: Addon, manifest: Manifest, row: SearchRow, url: String): StreamAnswer.Offer {
        val waitMs = limiter.take(addon.id, manifest.limits, addon.limits, row.cached == true)
        if (waitMs > 0) throw AddonFailure.limit("stream limit, free in ${(waitMs + 999) / 1000} s")
        val answer = try {
            json.get(addon, url, retryBusy = false)
        } catch (e: AddonFailure) {
            if (e.status != 429) throw e
            val perMinute = limiter.askedTooOften(addon.id, e.retryAfterSec)
            throw AddonFailure.limit("asked too often, $perMinute a minute from now on")
        }
        val offer = usable(StreamAnswer.read(answer, manifest.limits.cachedMarker, row.atmos))
        if (!offer.cached) limiter.gaveUncached(addon.id)
        return offer
    }

    private fun usable(answer: StreamAnswer): StreamAnswer.Offer = when (answer) {
        is StreamAnswer.Offer -> answer
        is StreamAnswer.Miss -> throw AddonFailure.miss(answer.why, if (answer.nothing) NOTHING else null)
    }

    /** For "Upgrade quality": the song's searches and files are asked again. */
    fun forget(songId: String) {
        searches.forget { it.songId == songId }
        streams.forget { it.songId == songId }
    }

    /** The song's files are asked for again, because their links have run out. */
    fun forgetLinks(songId: String) = streams.forget { it.songId == songId }

    private companion object {
        const val MINUTE = 60_000L
        const val NOTHING = 404
    }
}

/** A search's outcome, stereo and Atmos rows picked apart. */
internal class Found(val rows: Int, val stereo: Picked, val atmos: Picked)
