package org.simpmusic.fork.addonplay.store

import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.account.SecretCipher
import java.io.File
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

    fun lock(address: String): String = Base64.getEncoder().encodeToString(cipher.encrypt(address.encodeToByteArray()))

    /** Null when it was encrypted on another device. */
    fun unlock(secret: String): String? = try {
        cipher.decrypt(Base64.getDecoder().decode(secret))?.decodeToString()
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal val JSON = Json {
    ignoreUnknownKeys = true
    // A value from a newer version falls back to the default instead of losing the whole file.
    coerceInputValues = true
}
