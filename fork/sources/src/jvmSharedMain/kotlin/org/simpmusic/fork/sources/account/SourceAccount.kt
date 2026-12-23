/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.account

import kotlinx.serialization.Serializable
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import java.security.MessageDigest
import java.util.Locale

/** A source the user has added, without its password or token: those are only in the [AccountStore]. */
@Serializable
data class SourceAccount(
    /** The source part of every key it gives out, so it never changes, also not when the address does. */
    val id: String,
    val kind: SourceKind,
    val name: String,
    val address: String = "",
    val username: String = "",
    /** The chosen folders of [SourceKind.Device] on a PC. */
    val folders: List<String> = emptyList(),
    /** The user's id on a Jellyfin or Emby server. */
    val userId: String? = null,
    /** How this installation calls itself there. Two that share one would sign each other out. */
    val deviceId: String? = null,
) {
    val info: SourceInfo get() = SourceInfo(id, kind, name)

    companion object {
        const val DEVICE_ID = "device"

        /** Made from the account alone: the phone, the PC and a new installation all get the same keys for the same songs. */
        fun idFor(kind: SourceKind, address: String, username: String): String {
            if (kind == SourceKind.Device) return DEVICE_ID
            val account = "$address\n${username.lowercase(Locale.ROOT)}"
            val hash = MessageDigest.getInstance("SHA-256").digest(account.encodeToByteArray())
            return kind.name.lowercase(Locale.ROOT) + "-" + hash.take(6).joinToString("") { "%02x".format(it) }
        }
    }
}

/** A password or token. Only [value] shows it. */
class Secret(val value: String) {
    override fun toString() = "Secret"
}
