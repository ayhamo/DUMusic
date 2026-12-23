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

import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.JsonGet
import org.simpmusic.fork.addons.net.Links
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.addons.protocol.AddonAddress
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.protocol.ShareCode

/** What a pasted address turned out to be. [address] is what to store, as a secret. */
class DiscoveredAddon(val address: String, val manifest: Manifest) {
    override fun toString() = "DiscoveredAddon(${manifest.name}, ${Links.shownHost(address)})"
}

/** Finds the addon behind a pasted address (rulebook §2, "Discovery"). */
internal class Discovery(private val json: JsonGet, private val client: AddonClient) {
    /** @throws AddonFailure with a message to show when it is no addon that can be used. */
    suspend fun find(pasted: String, userAgent: String = UserAgents.FIREFOX): DiscoveredAddon {
        val given = (ShareCode.decode(pasted) ?: pasted).trim().trimEnd('/')
        val addon = Addon("", given, userAgent = userAgent)
        Links.refusal(addon.base)?.let { throw AddonFailure.error(it) }

        var failure: AddonFailure? = null
        val beside = AddonAddress.endpoint(addon.base, listOf("manifest.json"), emptyList())
        for (url in if (given.endsWith(".json", ignoreCase = true)) listOf(given, beside) else listOf(beside, given)) {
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
            return DiscoveredAddon(addon.base, manifest)
        }
        try {
            client.answersSearch(addon)
        } catch (e: AddonFailure) {
            throw failure?.takeIf { it.kind != AddonFailure.Kind.MISS } ?: AddonFailure.error("no addon at this address")
        }
        return DiscoveredAddon(addon.base, Manifest.unpublished(addon.host))
    }
}
