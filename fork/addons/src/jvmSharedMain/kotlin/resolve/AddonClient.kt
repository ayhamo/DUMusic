/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
import org.simpmusic.fork.addons.protocol.flag
import org.simpmusic.fork.addons.protocol.objects
import java.util.concurrent.ConcurrentHashMap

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

    /** The bases that gave a manifest since the app began. */
    private val published = ConcurrentHashMap.newKeySet<String>()

    /** One that never had a readable manifest was added because it answers a search, and is taken as it is. */
    suspend fun manifest(addon: Addon): Manifest = manifests.get(Key(addon.base, addon.userAgent, emptyList())) {
        val answer = try {
            json.get(addon, AddonAddress.endpoint(addon.base, listOf("manifest.json"), emptyList()))
        } catch (e: AddonFailure) {
            if (e.status == 404 || e.status in 200..299) null else throw e
        }
        val known = addon.hasManifest || addon.base in published
        val manifest = answer?.let { Manifest.read(it) } ?: if (known) atItsAddress(addon) else null
        if (manifest == null && known) throw AddonFailure.error(NO_MANIFEST)
        manifest?.also { published += addon.base } ?: Manifest.unpublished(addon.host)
    }

    /** The manifest of an addon that answers with it at the pasted address itself, as [Discovery] takes it too. */
    private suspend fun atItsAddress(addon: Addon): Manifest? = try {
        json.get(addon, AddonAddress.endpoint(addon.base, emptyList(), emptyList())).takeIf { Manifest.looksLike(it) }?.let { Manifest.read(it) }
    } catch (e: AddonFailure) {
        if (e.kind == AddonFailure.Kind.LIMIT || e.kind == AddonFailure.Kind.DOWN) throw e
        null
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
        return searches.get(Key(addon.base, addon.userAgent, listOf(url), song.id)) { json.get(addon, url)["tracks"].objects().take(RowPicker.MAX_READ) }
            .map { SearchRow.read(it, manifest.limits.cachedMarker) }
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
            json.get(addon, url, retry = false)
        } catch (e: AddonFailure) {
            if (e.kind == AddonFailure.Kind.LIMIT) limiter.notSent(addon.id)
            if (e.status != 429) throw e
            val perMinute = limiter.askedTooOften(addon.id, e.retryAfterSec)
            throw AddonFailure.limit("asked too often, $perMinute a minute from now on")
        }
        // Counted before it is judged: the addon's service did the work for one that can't be used too.
        if (answer[manifest.limits.cachedMarker].flag() != true) limiter.gaveUncached(addon.id)
        return usable(StreamAnswer.read(answer, manifest.limits.cachedMarker, row.atmos))
    }

    private fun usable(answer: StreamAnswer): StreamAnswer.Offer = when (answer) {
        is StreamAnswer.Offer -> answer
        // Never the addon's own words: they can quote the user's key, and this ends in the log.
        is StreamAnswer.Miss -> throw if (answer.nothing) AddonFailure.miss("has no file for it", NOTHING) else AddonFailure.miss(answer.why, null)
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
        const val NO_MANIFEST = "the addon doesn't say what it offers right now"
    }
}

/** A search's outcome, stereo and Atmos rows picked apart. */
internal class Found(val rows: Int, val stereo: Picked, val atmos: Picked)
