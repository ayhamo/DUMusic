/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
    /** Whether its manifest is where the app looks for it. Null in lists saved before this was kept. */
    val hasManifest: Boolean? = null,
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
