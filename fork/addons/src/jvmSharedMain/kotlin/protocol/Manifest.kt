/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.addons.limits.StreamLimits

data class SettingOption(val value: String, val label: String)

data class AddonSetting(val key: String, val default: String?, val options: List<SettingOption>)

/** What an addon says it is (rulebook §2). */
data class Manifest(
    val id: String,
    val name: String,
    val version: String,
    val resources: List<String>,
    val settings: List<AddonSetting>,
    val allowDownloads: Boolean,
    /** It answers only its own signed app, so it can't be used here. */
    val needsOwnApp: Boolean,
    val limits: StreamLimits,
    /** False for the stand-in of an addon that gave none. */
    val published: Boolean = true,
) {
    /** An addon that lists nothing gets the benefit of the doubt; one that lists things must have search. */
    val usable: Boolean get() = resources.isEmpty() || "search" in resources

    /** The choices for the quality picker; empty when there is nothing to choose. */
    val qualityOptions: List<SettingOption>
        get() = settings.firstOrNull { it.key == QUALITY }?.options.orEmpty()
            .distinctBy { it.value }.takeIf { it.size > 1 }.orEmpty()

    companion object {
        internal const val QUALITY = "quality"

        /** `<app>Auth: true`: the addon answers only calls signed by that app (rulebook §2). */
        private const val OWN_APP_KEY = "Auth"

        /** Null when [json] is not a manifest: it has no `id`. */
        internal fun read(json: JsonObject): Manifest? {
            val id = json["id"].text().trim().ifEmpty { return null }
            return Manifest(
                id = id,
                name = json["name"].text().ifBlank { id },
                version = json["version"].text(),
                resources = json["resources"].items().map { it.text().lowercase() },
                settings = json["settings"].objects().mapNotNull(::setting),
                allowDownloads = json["allowDownloads"].flag() ?: true,
                needsOwnApp = json.any { (key, value) -> key.endsWith(OWN_APP_KEY) && value.flag() == true },
                limits = StreamLimits.read(json["limits"] as? JsonObject),
            )
        }

        /** Whether a pasted address answered with a manifest and not some other JSON. */
        internal fun looksLike(json: JsonObject): Boolean =
            json["resources"] is JsonArray || (json["id"].text().isNotBlank() && (json["name"] != null || json["version"] != null))

        /** Stands in for an addon that publishes no manifest but answers a search. */
        internal fun unpublished(host: String) =
            Manifest(host, host, "", listOf("search", "stream"), emptyList(), true, false, StreamLimits.DEFAULT, published = false)

        private fun setting(o: JsonObject): AddonSetting? {
            val key = o["key"].text().trim().ifEmpty { return null }
            return AddonSetting(
                key = key,
                default = o["default"]?.takeIf { it !is JsonNull }?.text(),
                options = o["options"].objects().mapNotNull { option ->
                    val value = option["value"].text().ifEmpty { return@mapNotNull null }
                    SettingOption(value, option["label"].text().ifBlank { value })
                },
            )
        }
    }
}
