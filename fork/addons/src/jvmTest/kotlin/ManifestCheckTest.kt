/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.addons.check.Checked
import org.simpmusic.fork.addons.check.OfferCheck
import org.simpmusic.fork.addons.net.SafeGet
import org.simpmusic.fork.addons.protocol.LenientJson
import org.simpmusic.fork.addons.protocol.StreamAnswer
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ManifestCheckTest {
    private val net = FakeNet()
    private val addon = Addon("1", "https://addon.example/key")

    private fun check(kind: String, text: String, more: String = "", atmos: Boolean = false): Checked = runBlocking {
        net.json("cdn.example/list", text)
        val answer = LenientJson.parseToJsonElement("""{"url":"https://cdn.example/list","manifest":"$kind"$more}""") as JsonObject
        val offer = assertIs<StreamAnswer.Offer>(StreamAnswer.read(answer, atmosRow = atmos))
        OfferCheck(SafeGet(net)).check(addon, offer, 200.0, 5.0)
    }

    private fun why(kind: String, text: String, more: String = "", atmos: Boolean = false) =
        (check(kind, text, more, atmos) as? Checked.Refused)?.refusal?.why

    private fun media(tags: String = "", segments: String = "#EXTINF:100,\na.m4s\n#EXTINF:100,\nb.m4s", end: String = "#EXT-X-ENDLIST") =
        "#EXTM3U\n$tags\n$segments\n$end"

    @Test
    fun hlsRefusals() {
        assertEquals(null, why("hls", media()))
        assertEquals("encrypted", why("hls", media("#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"k\"")))
        assertEquals(null, why("hls", media("#EXT-X-KEY:METHOD=NONE")))
        assertEquals("live", why("hls", media(end = "")))
        assertEquals("more than one init segment", why("hls", media("#EXT-X-MAP:URI=\"i1\"\n#EXT-X-MAP:URI=\"i2\"")))
        assertEquals("unreadable", why("hls", media("#EXT-X-MAP:BYTERANGE=\"5@0\"")))
        assertEquals("unreadable", why("hls", media(segments = "")))
        assertEquals("unreadable", why("hls", media("#EXT-X-BYTERANGE:0@0")))
        assertEquals("unreadable", why("hls", "<html>"))
        assertEquals("not https", why("hls", media(segments = "#EXTINF:200,\nhttp://cdn.example/a")))
        assertEquals("points at this machine", why("hls", media(segments = "#EXTINF:200,\nhttps://127.0.0.1/a")))
        assertEquals("30 s long, the song is 200 s", why("hls", media(segments = "#EXTINF:30,\na.ts")))
    }

    @Test
    fun hlsMaster() {
        net.json("cdn.example/best", media("#EXT-X-MAP:URI=\"init.mp4\""))
        net.file("cdn.example/init.mp4", TestFiles.mp4("fLaC", 200, size = 0))
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=9000000,CODECS="avc1.64001f,mp4a.40.2"
            video
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS="ec-3"
            dolby
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="fLaC"
            best
            #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
            small
        """.trimIndent()
        val good = assertIs<Checked.Good>(check("hls", master, ",\"format\":\"flac\""))
        assertEquals(listOf<Any?>("https://cdn.example/best", "flac", 200.0, true), listOf(good.url, good.format.codec, good.durationSec, good.verified))

        val dolby = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"ec-3\"\nbest"
        assertEquals("Dolby only", why("hls", dolby))
        assertEquals("encrypted", why("hls", "$master\n#EXT-X-SESSION-KEY:METHOD=AES-128,URI=\"k\""))
        net.file("cdn.example/init.mp4", TestFiles.mp4("mp4a", 200, size = 0))
        assertEquals("said lossless, is aac", why("hls", master, ",\"format\":\"flac\""))
    }

    @Test
    fun aSignInGoesOnlyToTheServerItWasMadeFor() {
        net.json("else.example/best", media("#EXT-X-MAP:URI=\"init.mp4\""))
        net.file("else.example/init.mp4", TestFiles.mp4("fLaC", 200, size = 0))
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS=\"fLaC\"\nhttps://else.example/best"
        assertIs<Checked.Good>(check("hls", master, ",\"headers\":{\"Authorization\":\"secret\",\"Referer\":\"x\"}"))
        assertEquals(
            listOf<Any?>("https://cdn.example/list" to "secret", "https://else.example/best" to null, "https://else.example/init.mp4" to null),
            net.asked.map { it.url to it.headers["Authorization"] },
        )
        assertEquals(setOf<String?>("x"), net.asked.map { it.headers["Referer"] }.toSet())
    }

    private fun mpd(
        sets: String = "<AdaptationSet mimeType=\"audio/mp4\"><Representation id=\"r1\" codecs=\"mp4a.40.2\" bandwidth=\"320000\"><BaseURL>a.mp4</BaseURL></Representation></AdaptationSet>",
        root: String = "",
        periods: Int = 1,
    ) = "<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" mediaPresentationDuration=\"PT3M20S\" $root>${"<Period>$sets</Period>".repeat(periods)}</MPD>"

    private fun set(inner: String, codecs: String = "flac") =
        "<AdaptationSet contentType=\"audio\"><Representation id=\"r\" codecs=\"$codecs\" bandwidth=\"900000\" audioSamplingRate=\"96000\">$inner</Representation></AdaptationSet>"

    @Test
    fun dash() {
        val good = assertIs<Checked.Good>(check("dash", mpd()))
        assertEquals(listOf<Any?>("r1", 200.0, "aac", 320), listOf(good.representationId, good.durationSec, good.format.codec, good.format.kbps))
        val template = """<SegmentTemplate media="s${'$'}Number${'$'}.m4s" initialization="i.mp4" duration="4"/>"""
        val flac = assertIs<Checked.Good>(check("dash", mpd(set(template)), ",\"format\":\"flac\""))
        assertEquals("flac" to 96_000, flac.format.codec to flac.format.sampleRate)

        assertEquals("live", why("dash", mpd(root = "type=\"dynamic\"")))
        assertEquals("more than one Period", why("dash", mpd(periods = 2)))
        assertEquals("encrypted", why("dash", mpd(set("<ContentProtection schemeIdUri=\"x\"/>"))))
        assertEquals("Dolby only", why("dash", mpd(set("", "ec-3"))))
        assertEquals(null, why("dash", mpd(set("", "ec-3")), ",\"codec\":\"eac3\"", atmos = true))
        assertEquals("not Atmos", why("dash", mpd(), ",\"codec\":\"eac3\"", atmos = true))
        assertEquals("unreadable", why("dash", mpd("")))
        assertEquals("unreadable", why("dash", mpd(set("<SegmentTemplate media=\"s\"><SegmentTimeline/></SegmentTemplate>"))))
        assertEquals("unreadable", why("dash", mpd(set("<SegmentBase indexRange=\"90-10\"/>"))))
        assertEquals("not https", why("dash", mpd(set("<BaseURL>http://cdn.example/a</BaseURL>"))))
        assertEquals("unreadable", why("dash", "<!DOCTYPE x [<!ENTITY a \"b\">]>" + mpd()))
        assertEquals("unreadable", why("dash", mpd().dropLast(10)))
        assertEquals("said lossless, is aac", why("dash", mpd(), ",\"format\":\"flac\""))
        assertEquals("unreadable", why("dash", mpd("<a>".repeat(50_000) + "</a>".repeat(50_000))))
    }
}
