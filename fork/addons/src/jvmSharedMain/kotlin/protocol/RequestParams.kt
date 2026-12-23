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
package org.simpmusic.fork.addons.protocol

import org.simpmusic.fork.addons.Tier

/** The settings sent with every search and stream request (rulebook §1). */
internal object RequestParams {
    private const val ATMOS = "atmos"
    private val ATMOS_OFF = Regex("0|false|off|no|none|never|stereo", RegexOption.IGNORE_CASE)

    private val LOW_WORDS = Regex("low|96|128|min", RegexOption.IGNORE_CASE)
    private val HIGH_WORDS = Regex("high|320|normal|standard", RegexOption.IGNORE_CASE)
    // Sample rates only with their unit, so "96 kbps" is never hi-res.
    private val HIRES_WORDS = Regex("hi[ _-]?res|24[ -]?bit|(192|176\\.4|96|88\\.2) *k *(hz)?(?!bp)", RegexOption.IGNORE_CASE)
    private val CD_WORDS = Regex("(?<![a-z0-9])cd(?![a-z0-9])|16[ -]?bit|44\\.1", RegexOption.IGNORE_CASE)
    private val LOSSY_WORDS = Regex("kbps|mp3|aac|opus|vorbis|(?<![a-z0-9])ogg(?![a-z0-9])", RegexOption.IGNORE_CASE)

    /**
     * The declared defaults in the addon's order, then `quality`.
     *
     * @param picked the user's quality choice for this addon; only [Tier.LOSSLESS] sends it.
     * @param atmos ask for the Atmos mix. Otherwise a declared `atmos` setting is sent as off, whatever
     *   its default: an Atmos answer would be refused after its `/stream` call was spent.
     * @param sayStereo send `atmos=false` also to an addon that declares no such setting: its search was
     *   just asked for Atmos.
     */
    fun of(manifest: Manifest?, tier: Tier, picked: String?, atmos: Boolean = false, sayStereo: Boolean = false): List<Pair<String, String>> {
        val settings = manifest?.settings.orEmpty()
        val out = mutableListOf<Pair<String, String>>()
        for (setting in settings) {
            when {
                setting.key == Manifest.QUALITY -> Unit
                setting.key.equals(ATMOS, ignoreCase = true) -> if (!atmos) out += ATMOS to off(setting)
                setting.default != null -> out += setting.key to setting.default
            }
        }
        if (atmos) out += ATMOS to "true" else if (sayStereo && out.none { it.first == ATMOS }) out += ATMOS to "false"
        out += Manifest.QUALITY to quality(settings.firstOrNull { it.key == Manifest.QUALITY }?.options.orEmpty(), tier, picked)
        return out
    }

    private fun off(setting: AddonSetting) =
        setting.options.firstOrNull { ATMOS_OFF.matches(it.value.trim()) }?.value ?: "false"

    private fun quality(options: List<SettingOption>, tier: Tier, picked: String?): String {
        val first = options.firstOrNull()?.value ?: return if (tier == Tier.HIGH || tier == Tier.LOW) tier.name else Tier.LOSSLESS.name
        fun naming(words: Regex) = options.firstOrNull { words.containsMatchIn(it.value) || words.containsMatchIn(it.label) }?.value
        fun losslessNaming(words: Regex) = options.firstOrNull {
            val text = "${it.value} ${it.label}"
            words.containsMatchIn(text) && !LOSSY_WORDS.containsMatchIn(text)
        }?.value
        val exact = options.firstOrNull { it.value.equals(tier.name, ignoreCase = true) }?.value
        return when (tier) {
            Tier.LOSSLESS -> picked?.takeIf { p -> options.any { it.value == p } } ?: first
            Tier.HIRES -> losslessNaming(HIRES_WORDS) ?: first
            Tier.CD -> losslessNaming(CD_WORDS) ?: options.firstOrNull { it.value.equals("lossless", ignoreCase = true) }?.value ?: first
            Tier.HIGH -> exact ?: naming(HIGH_WORDS) ?: first
            // Addons list their best first, so with nothing low the last is the smallest.
            Tier.LOW -> exact ?: naming(LOW_WORDS) ?: naming(HIGH_WORDS) ?: options.last().value
        }
    }
}
