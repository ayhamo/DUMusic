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
package org.simpmusic.fork.addons

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.addons.check.Decoders.Companion.anyAtmos
import org.simpmusic.fork.addons.check.OfferCheck
import org.simpmusic.fork.addons.check.Refusal
import org.simpmusic.fork.addons.limits.LimitStore
import org.simpmusic.fork.addons.match.ChannelName
import org.simpmusic.fork.addons.limits.StreamLimiter
import org.simpmusic.fork.addons.net.JsonGet
import org.simpmusic.fork.addons.net.OkHttpWire
import org.simpmusic.fork.addons.net.SafeGet
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.addons.net.Wire
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.resolve.AddonClient
import org.simpmusic.fork.addons.resolve.AddonHealth
import org.simpmusic.fork.addons.resolve.AddonOptions
import org.simpmusic.fork.addons.resolve.AddonOutcome
import org.simpmusic.fork.addons.resolve.AddonReport
import org.simpmusic.fork.addons.resolve.DiscoveredAddon
import org.simpmusic.fork.addons.resolve.Discovery
import org.simpmusic.fork.addons.resolve.Lane
import org.simpmusic.fork.addons.resolve.LaneTools
import org.simpmusic.fork.addons.resolve.Race
import org.simpmusic.fork.addons.resolve.RefusedRows
import org.simpmusic.fork.addons.resolve.SetAside

/**
 * The module's front door: finds a song's best copy among the user's addons. Keep one for the whole
 * app; it holds the request counts and the answers given so far. Safe to call from any thread.
 */
class AddonResolver internal constructor(wire: Wire, scope: CoroutineScope, store: LimitStore, private val decoders: Decoders, now: () -> Long) {
    /**
     * @param client a plain client: one with the app's own sign-ins would send them to addons.
     * @param scope outlives any one song, on a background dispatcher.
     * @param store keeps the request counts when the app closes.
     */
    constructor(client: OkHttpClient, scope: CoroutineScope, store: LimitStore = LimitStore.None, decoders: Decoders = Decoders.STEREO_ONLY) :
        this(OkHttpWire(client), scope, store, decoders, System::currentTimeMillis)

    private val http = SafeGet(wire)
    private val json = JsonGet(http, now)
    private val client = AddonClient(json, StreamLimiter(store, now), scope, now)
    private val health = AddonHealth(now)
    private val refused = RefusedRows()
    private val tools = LaneTools(client, OfferCheck(http), health, refused, decoders)

    /** Reads what the user pasted. Throws an `AddonFailure` whose message can be shown. */
    suspend fun discover(pasted: String, userAgent: String = UserAgents.FIREFOX): DiscoveredAddon = Discovery(json, client).find(pasted, userAgent)

    /** The addon's manifest, for its name and quality picker. Throws an `AddonFailure`. */
    suspend fun manifest(addon: Addon): Manifest = client.manifest(addon)

    /**
     * Looks a song up, for the next one in the queue: it sends searches only, so it costs none of the
     * addons' stream requests, and [open] then starts from the kept answers.
     */
    suspend fun find(addons: List<Addon>, song: Song, options: AddonOptions = AddonOptions()): List<AddonReport> = coroutineScope {
        lanes(addons, song, options).map { lane ->
            async {
                lane.find()
                lane.report()
            }
        }.awaitAll()
    }

    /**
     * The song's copy, checked and ready to play. Call it only when the song is needed, at most 25 s
     * ahead: every stream request counts, and may add the song to the user's debrid account.
     *
     * @param addons the user's active ones, best first.
     */
    suspend fun open(addons: List<Addon>, song: Song, options: AddonOptions = AddonOptions()): AddonOutcome {
        if (refused.enough(song.id)) return AddonOutcome(null, emptyList(), limited = false)
        val lanes = lanes(addons, song, options)
        val atmos = if (atmosWanted(options)) Race.first(lanes.map { lane -> suspend { lane.open(atmos = true) } }) else null
        val copy = atmos ?: Race.first(lanes.map { lane -> suspend { lane.open(atmos = false) } })
        return AddonOutcome(copy, lanes.map { it.report() }, limited = copy == null && lanes.any { it.limited })
    }

    /** A copy failed after it was given (it didn't decode, it isn't the same sound). [open] then gives the next one. */
    fun refuse(song: Song, copy: AddonCopy, refusal: Refusal) {
        refused.add(song.id, copy.addonId, copy.rowId)
        if (refusal.wrongFile) health.wrongFile(copy.addonId, refusal.why)
    }

    /** "Upgrade quality": the song is asked for afresh, refused rows included. */
    fun forget(song: Song) {
        client.forget(song.id)
        refused.forget(song.id)
    }

    /** The links given for [song] no longer open: [open] asks for new ones, searches and refusals kept. */
    fun forgetLinks(song: Song) = client.forgetLinks(song.id)

    /** Why and how long an addon is left alone, or null. */
    fun setAside(addon: Addon): SetAside? = health.setAside(addon.id)

    /** The user wants a set-aside addon asked again now. */
    fun retry(addon: Addon) = health.clear(addon.id)

    private fun lanes(addons: List<Addon>, song: Song, options: AddonOptions) =
        ChannelName.tidy(song).let { tidy -> addons.map { Lane(tools, it, tidy, options, atmosWanted(options)) } }

    /** Whether this device has a decoder for any Dolby Atmos format. The first answer takes a moment. */
    fun playsAtmos(): Boolean = decoders.anyAtmos()

    private fun atmosWanted(options: AddonOptions) = options.atmos && playsAtmos()
}
