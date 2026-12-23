/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.error

import org.simpmusic.fork.subsonic.address.ServerAddress
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The failures a test can't cause on its own machine, by type. */
class NetworkFailureTest {
    private fun describe(error: Throwable, address: String = "music.example.com") =
        networkFailure(error, ServerAddress.of(address))

    @Test
    fun `an unknown name`() {
        val failure = assertIs<SubsonicException.ServerNotFound>(describe(UnknownHostException("music.nowhere"), "music.nowhere"))
        assertTrue(failure.message!!.startsWith("Can't find a server called music.nowhere"))
    }

    @Test
    fun `a Tailscale address also mentions Tailscale`() {
        val failure = describe(IOException(ConnectException("Failed to connect")), "100.88.1.2:4533")
        assertTrue(failure.message!!.endsWith("and that Tailscale is on"))
    }

    @Test
    fun `Android refusing plain http`() {
        val error = UnknownServiceException("CLEARTEXT communication to 192.168.1.5 not permitted by network security policy")
        assertIs<SubsonicException.PlainHttpBlocked>(describe(error, "http://192.168.1.5"))
    }

    @Test
    fun `a certificate nobody vouches for doesn't suggest http`() {
        val error = SSLHandshakeException("PKIX path building failed").apply { initCause(CertificateException("untrusted")) }
        assertIs<SubsonicException.UntrustedCertificate>(describe(error))
    }

    @Test
    fun `a handshake that only times out is still a missing https`() {
        val error = SocketTimeoutException("Read timed out").apply {
            stackTrace = arrayOf(StackTraceElement("sun.security.ssl.SSLSocketImpl", "startHandshake", "SSLSocketImpl.java", 1))
        }
        assertIs<SubsonicException.NoSecureConnection>(describe(error))
        assertIs<SubsonicException.Timeout>(describe(SocketTimeoutException("timeout")))
    }

    @Test
    fun `anything else, with only its type for the log`() {
        val failure = describe(IOException("https://music.example.com/rest/ping?t=secret"))
        assertEquals("Couldn't connect", failure.message)
        assertEquals("IOException", failure.detail)
    }
}
