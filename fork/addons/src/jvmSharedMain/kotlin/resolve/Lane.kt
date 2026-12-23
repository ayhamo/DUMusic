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

import kotlinx.coroutines.CancellationException
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.check.Checked
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.addons.check.Decoders.Companion.playsAtmos
import org.simpmusic.fork.addons.check.Decoders.Companion.playsStereo
import org.simpmusic.fork.addons.check.OfferCheck
import org.simpmusic.fork.addons.check.Refusal
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.Links
import org.simpmusic.fork.addons.pick.Isrc
import org.simpmusic.fork.addons.pick.Quality
import org.simpmusic.fork.addons.pick.RowPicker
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.protocol.SearchRow

/** The parts every lane shares. */
internal class LaneTools(
    val client: AddonClient,
    val check: OfferCheck,
    val health: AddonHealth,
    val refused: RefusedRows,
    val decoders: Decoders,
)

/** One addon's way through a song: its search, then its rows one by one until one passes. */
internal class Lane(
    private val tools: LaneTools,
    private val addon: Addon,
    private val song: Song,
    private val options: AddonOptions,
    private val atmosWanted: Boolean,
) {
    /** Judged once: a wrong file of this very song leaves the addon its other rows. */
    private val aside = tools.health.setAside(addon.id)?.takeIf { !tools.refused.any(song.id, addon.id) }
    private val notes = LinkedHashSet<String>()
    private val slackSec = RowPicker.slack(options.slackSec, options.forDownload)
    private var name = addon.host
    private var matches = 0
    private var wrongFile: String? = null

    @Volatile
    var limited = false
        private set

    fun report() = synchronized(notes) { AddonReport(addon.id, name, matches, notes.toList()) }

    /** Search only: no request that costs anything. */
    suspend fun find() {
        guarded { search() }
    }

    /** The first row of the stereo or the Atmos list that passes every check. */
    suspend fun open(atmos: Boolean): AddonCopy? = guarded {
        val (manifest, found) = search() ?: return@guarded null
        val rows = (if (atmos) found.atmos else found.stereo).open
        val copy = rows.firstNotNullOfOrNull { row -> tryRow(manifest, row) }
        val wrong = wrongFile
        when {
            copy != null -> tools.health.clear(addon.id)
            wrong != null -> tools.health.wrongFile(addon.id, wrong)
            else -> tools.health.answered(addon.id)
        }
        copy
    }

    private suspend fun search(): Pair<Manifest, Found>? {
        Links.refusal(addon.base)?.let { return nothing(it) }
        aside?.let { return nothing("set aside: ${it.why}") }
        val manifest = tools.client.manifest(addon)
        name = manifest.name
        when {
            manifest.needsOwnApp -> return nothing(AddonFailure.OWN_APP)
            !manifest.usable -> return nothing("has no search")
            options.forDownload && !manifest.allowDownloads -> return nothing("allows no downloads")
        }
        val found = tools.client.search(addon, manifest, song, options.tier, atmosWanted, slackSec)
        matches = found.stereo.open.size + found.atmos.open.size
        if (matches == 0) note(if (found.rows == 0) "not found" else found.stereo.refused.joinToString { it.why }.ifEmpty { "not found" })
        return manifest to found
    }

    private suspend fun tryRow(manifest: Manifest, row: SearchRow): AddonCopy? {
        if (tools.refused.has(song.id, addon.id, row.id)) return nothing("refused before")
        val offer = try {
            tools.client.stream(addon, manifest, song, row, options.tier, atmosWanted)
        } catch (e: AddonFailure) {
            // A miss is this row's alone; anything else is the addon's, and its other rows would fare the same.
            if (e.kind != AddonFailure.Kind.MISS) throw e
            return nothing(e.message.orEmpty())
        }
        val stated = offer.format
        // What is plainly too little by the addon's own word isn't worth reading.
        if (stated.codec != null || stated.tier != null) tooLittle(stated)?.let { return nothing(it) }
        if (!plays(stated)) return nothing(Decoders.NONE_HERE)

        val good = when (val checked = tools.check.check(addon, offer, song.durationSec, slackSec)) {
            is Checked.Refused -> return refuse(checked.refusal)
            is Checked.Good -> checked
        }
        tooLittle(good.format)?.let { return nothing(it) }
        if (!plays(good.format)) return nothing(Decoders.NONE_HERE)
        return AddonCopy(
            addonId = addon.id,
            addonName = manifest.name,
            addonHost = addon.host,
            rowId = row.id,
            url = good.url,
            headers = offer.headers,
            userAgent = addon.userAgent,
            transport = offer.transport,
            format = good.format,
            representationId = good.representationId,
            durationSec = good.durationSec ?: row.durationSec,
            sizeBytes = good.sizeBytes,
            cached = offer.cached,
            verified = good.verified,
            why = listOf(
                if (row.isrc != null && row.isrc == Isrc.of(song.isrc)) "same ISRC" else "title and artist match",
                if (good.verified) "format read from the file" else "format as the addon says",
            ).joinToString(),
        )
    }

    private fun tooLittle(format: AudioFormat): String? {
        Quality.floorRefusal(format, options.youtubeKbps)?.let { return it }
        return if (Quality.rank(format) < options.minRank) "no better than what plays" else null
    }

    private fun plays(format: AudioFormat) =
        if (format.atmos) tools.decoders.playsAtmos(format.codec) else tools.decoders.playsStereo(format.codec)

    private fun refuse(refusal: Refusal): Nothing? {
        if (refusal.wrongFile) wrongFile = refusal.why
        return nothing(refusal.why)
    }

    private fun note(why: String) = synchronized(notes) { notes += why }

    private fun nothing(why: String): Nothing? {
        note(why)
        return null
    }

    /** An addon's trouble ends its own lane, never the race. */
    private suspend fun <T : Any> guarded(work: suspend () -> T?): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: AddonFailure) {
        when (e.kind) {
            AddonFailure.Kind.LIMIT -> limited = true
            AddonFailure.Kind.MISS -> Unit
            AddonFailure.Kind.DOWN, AddonFailure.Kind.ERROR -> if (e.message != AddonFailure.OWN_APP) tools.health.fault(addon.id, e.message.orEmpty())
        }
        nothing(e.message.orEmpty())
    } catch (e: Exception) {
        // Its class alone: the message could quote an address.
        tools.health.fault(addon.id, "unusable answer")
        nothing("unusable answer (${e.javaClass.simpleName})")
    }
}
