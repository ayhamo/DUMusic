/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.resolve

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.JsonGet
import org.simpmusic.fork.addons.net.Links
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.addons.protocol.AddonAddress
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.protocol.ShareCode

/**
 * What a pasted address turned out to be. [address] is what to store, as a secret.
 *
 * @param hasManifest the manifest is where it is looked for again: at `{base}/manifest.json` or the base itself.
 *   False for one from another `*.json` file, whose name isn't kept.
 */
class DiscoveredAddon(val address: String, val manifest: Manifest, val hasManifest: Boolean) {
    override fun toString() = "DiscoveredAddon(${manifest.name}, ${Links.shownHost(address)})"
}

/** Finds the addon behind a pasted address (rulebook §2, "Discovery"). */
internal class Discovery(private val json: JsonGet, private val client: AddonClient) {
    /** @throws AddonFailure with a message to show when it is no addon that can be used. */
    suspend fun find(pasted: String, userAgent: String = UserAgents.FIREFOX): DiscoveredAddon {
        // A `/` at the end of a query belongs to it.
        val given = (ShareCode.decode(pasted) ?: pasted).trim().let { if ('?' in it) it else it.trimEnd('/') }
        val addon = Addon("", given, userAgent = userAgent)
        Links.refusal(addon.base)?.let { throw AddonFailure.error(it) }

        var failure: AddonFailure? = null
        val beside = AddonAddress.endpoint(addon.base, listOf("manifest.json"), emptyList())
        val isFile = given.substringBefore('?').endsWith(".json", ignoreCase = true)
        for (url in if (isFile) listOf(given, beside) else listOf(beside, given)) {
            val answer = try {
                json.get(addon, url)
            } catch (e: AddonFailure) {
                if (e.message == AddonFailure.OWN_APP) throw e
                failure = failure ?: e
                continue
            }
            val manifest = answer.takeIf { Manifest.looksLike(it) }?.let { Manifest.read(it) } ?: continue
            if (manifest.needsOwnApp) throw AddonFailure.error(AddonFailure.OWN_APP)
            if (!manifest.usable) throw AddonFailure.error("this addon has no search")
            return DiscoveredAddon(addon.base, manifest, hasManifest = !isFile || url.toHttpUrlOrNull() == beside.toHttpUrlOrNull())
        }
        try {
            client.answersSearch(addon)
        } catch (e: AddonFailure) {
            throw failure?.takeIf { it.kind != AddonFailure.Kind.MISS } ?: AddonFailure.error("no addon at this address")
        }
        return DiscoveredAddon(addon.base, Manifest.unpublished(addon.host), hasManifest = false)
    }
}
