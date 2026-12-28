/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis.apple

import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.simpmusic.fork.addons.Song

/** Which row of Apple Music's catalogue a song's analysis is taken from; nothing goes over the network. */
class AppleMusicTest {
    private val asked = mutableListOf<String>()
    private val song = Song("v", "Some Song", "Someone", 200.0, isrc = "USABC2500001")

    private fun row(id: String) = """{"id":"$id","attributes":{"name":"Some Song","artistName":"Someone","durationInMillis":200000}}"""

    /** Apple with the song as "1" under its ISRC and as [searched] in a search; only [analysed] have an analysis. */
    private fun apple(searched: String, vararg analysed: String): AppleMusic {
        val token = "eyJh." + Base64.getUrlEncoder().withoutPadding().encodeToString("""{"iss":"AMPWebPlay"}""".toByteArray()) + ".x"
        val client =
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.toString()
                val id = url.substringAfter("audio-analysis?ids=", "")
                val body =
                    when {
                        "audio-analysis" in url -> """{"data":[${if (id in analysed) """{"id":"$id","attributes":{}}""" else ""}]}""".also { asked += "analysis $id" }
                        "isrc" in url -> """{"data":[${row("1")}]}""".also { asked += "isrc" }
                        "/search?" in url -> """{"results":{"songs":{"data":[${row(searched)}]}}}""".also { asked += "search" }
                        url.endsWith(".js") -> "const t=\"$token\""
                        else -> "<script src=\"/assets/index~abc.js\"></script>"
                    }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
            }.build()
        return AppleMusic(client)
    }

    @Test
    fun theIsrcIsEnoughWhenItsRowIsAnalysed() {
        assertEquals("1", apple("2", "1", "2").find(song)?.id)
        assertEquals(listOf("isrc", "analysis 1"), asked)
    }

    @Test
    fun aRowWithoutAnAnalysisLeavesItToTheSearch() {
        assertEquals("2", apple("2", "2").find(song)?.id)
        assertEquals(listOf("isrc", "analysis 1", "search", "analysis 2"), asked)
    }

    @Test
    fun theSameRowIsNotAskedForTwice() {
        assertNull(apple("1").find(song))
        assertEquals(listOf("isrc", "analysis 1", "search"), asked)
    }
}
