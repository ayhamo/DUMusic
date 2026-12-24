/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.smb

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.http.typeNames
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/** SMB 2 and 3 by the smbj library (Apache-2.0). SMB 1 is not offered: it is unsafe and long switched off. */
internal class SmbjShare private constructor(private val client: SMBClient, private val share: DiskShare) : SmbShare {
    override fun list(path: String): List<SmbFile> = translated {
        share.list(path.onWire()).map {
            SmbFile(it.fileName, it.fileAttributes and FOLDER != 0L, it.endOfFile, it.lastWriteTime.toEpochMillis())
        }
    }

    override fun open(path: String): SmbHandle = translated {
        val file = share.openFile(
            path.onWire(),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        SmbjHandle(file, file.fileInformation.standardInformation.endOfFile)
    }

    override fun close() = client.close()

    private class SmbjHandle(private val file: File, override val length: Long) : SmbHandle {
        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int =
            translated { file.read(buffer, position, offset, count) }

        override fun close() = translated { file.close() }
    }

    companion object {
        private const val FOLDER = 0x10L

        /** The status a server gives when only the connection or its session is over. */
        private val GONE = setOf("STATUS_NETWORK_NAME_DELETED", "STATUS_USER_SESSION_DELETED", "STATUS_FILE_CLOSED", "STATUS_CONNECTION_RESET")

        fun connect(address: SmbAddress, username: String, password: String): SmbShare {
            val config = SmbConfig.builder().withTimeout(20, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS)
            val client = SMBClient(config.withTransportLayerFactory(PromptTransport).build())
            return try {
                translated {
                    val session = client.connect(address.host, address.port).authenticate(login(username, password))
                    val share = session.connectShare(address.share) as? DiskShare
                    SmbjShare(client, share ?: throw SourceException(Problem.Address, "That share holds no files"))
                }
            } catch (e: IOException) {
                client.close()
                throw e
            }
        }

        /** Guest and not "anonymous", which Windows and Samba refuse. `DOMAIN\name` is a name in a domain. */
        private fun login(username: String, password: String): AuthenticationContext {
            if (username.isBlank()) return AuthenticationContext.guest()
            return AuthenticationContext(username.substringAfter('\\'), password.toCharArray(), username.substringBefore('\\', ""))
        }

        private fun String.onWire() = replace('/', '\\')

        private inline fun <T> translated(action: () -> T): T = try {
            action()
        } catch (e: SMBApiException) {
            throw refusal(e.status.name) ?: IOException(e.typeNames())
        } catch (e: SMBRuntimeException) {
            throw IOException(e.typeNames())
        }

        /** Null when only the connection is gone. */
        internal fun refusal(status: String): SourceException? = when {
            status in GONE -> null
            status == "STATUS_BAD_NETWORK_NAME" -> SourceException(Problem.NotFound, "The server has no shared folder with that name", status)
            "NOT_FOUND" in status || status == "STATUS_NO_SUCH_FILE" -> SourceException(Problem.NotFound, "That file or folder isn't there any more", status)
            status == "STATUS_ACCESS_DENIED" -> SourceException(Problem.NotAllowed, "This account may not open that", status)
            "LOGON" in status || "PASSWORD" in status || "ACCOUNT" in status -> SourceException(Problem.Login, "The server doesn't accept this login", status)
            else -> SourceException(Problem.Server, "The server couldn't do that", status)
        }
    }
}
