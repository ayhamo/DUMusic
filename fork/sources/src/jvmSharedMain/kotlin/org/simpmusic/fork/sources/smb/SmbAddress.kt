/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.smb

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import java.util.Locale

/** A folder in a Windows or NAS share. [folder] uses `/` and is "" for the whole share. */
internal data class SmbAddress(val host: String, val port: Int, val share: String, val folder: String) {
    override fun toString(): String {
        val shownHost = if (':' in host) "[$host]" else host
        val shownPort = if (port == DEFAULT_PORT) "" else ":$port"
        return "smb://$shownHost$shownPort/$share" + if (folder.isEmpty()) "" else "/$folder"
    }

    companion object {
        const val DEFAULT_PORT = 445
        private val HOST = Regex("""^(?:\[([0-9A-Fa-f:.]+)]|([^:\[\]]+))(?::(\d{1,5}))?$""")

        /** Reads `smb://nas/Music/Albums`, `\\NAS\Music` and `nas/Music`; a name and password in it are dropped. */
        fun parse(typed: String): SmbAddress {
            val parts = typed.trim().replace('\\', '/').replace(Regex("^(?i:smb|cifs):"), "").split('/').filter { it.isNotBlank() }
            val host = HOST.matchEntire(parts.firstOrNull().orEmpty().substringAfterLast('@'))
                ?: throw SourceException(Problem.Address, "That isn't an address of a shared folder. Try something like smb://192.168.1.5/Music")
            val port = host.groupValues[3].ifEmpty { null }?.toInt() ?: DEFAULT_PORT
            if (port !in 1..65_535) throw SourceException(Problem.Address, "That port doesn't exist")
            if (parts.size < 2) throw SourceException(Problem.Address, "Add the name of the shared folder, like smb://${parts[0].substringAfterLast('@')}/Music")
            if (".." in parts) throw SourceException(Problem.Address, "The address can't have .. in it")
            val name = host.groupValues[1].ifEmpty { host.groupValues[2] }.lowercase(Locale.ROOT)
            return SmbAddress(name, port, parts[1], parts.drop(2).joinToString("/"))
        }
    }
}
