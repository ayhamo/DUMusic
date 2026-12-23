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
package org.simpmusic.fork.addonplay.store

import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.account.SecretCipher
import java.io.File
import java.io.IOException
import java.util.Base64

/** One addon as the file holds it. Only [secret], its encrypted address, could tell the user's key. */
@Serializable
internal data class SavedAddon(
    val id: String,
    val name: String,
    val host: String,
    val secret: String,
    val enabled: Boolean = true,
    val quality: String? = null,
    val qualities: List<SavedQuality> = emptyList(),
    val agent: AddonAgent = AddonAgent.FIREFOX,
    val limits: AddonLimits = AddonLimits.AUTOMATIC,
    val downloads: Boolean = true,
)

@Serializable
internal data class SavedQuality(val value: String, val label: String)

@Serializable
internal data class SavedAddons(
    val addons: List<SavedAddon> = emptyList(),
    val atmos: Boolean = false,
    /** What the user chose for single songs, oldest first: a video id and `youtube` or an addon's id. */
    val choices: Map<String, String> = emptyMap(),
)

/**
 * The addons in a file of their own, so SimpMusic's backup and sync, which take the settings and the database,
 * never carry a key away. Addresses are encrypted with [cipher], which is stronger than how sign-ins are kept.
 */
internal class AddonFile(private val file: File, private val cipher: SecretCipher) {
    fun read(): SavedAddons = try {
        if (file.exists()) JSON.decodeFromString(SavedAddons.serializer(), file.readText()) else SavedAddons()
    } catch (_: SerializationException) {
        SavedAddons() // damaged: adding them again is the only way on
    }

    fun write(content: SavedAddons) = file.replaceWith(JSON.encodeToString(SavedAddons.serializer(), content))

    /** @throws IOException also when the device's key store fails, which has many exceptions of its own for that. */
    fun lock(address: String): String = try {
        Base64.getEncoder().encodeToString(cipher.encrypt(address.encodeToByteArray()))
    } catch (e: Exception) {
        throw IOException("the address couldn't be encrypted", e)
    }

    /** Null when it was encrypted on another device, or the key store fails. */
    fun unlock(secret: String): String? = try {
        cipher.decrypt(Base64.getDecoder().decode(secret))?.decodeToString()
    } catch (_: Exception) {
        null
    }
}

internal val JSON = Json {
    ignoreUnknownKeys = true
    // A value from a newer version falls back to the default instead of losing the whole file.
    coerceInputValues = true
}
