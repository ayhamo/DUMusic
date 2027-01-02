/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.addons.check.Refusal
import org.simpmusic.fork.addons.limits.LimitMemory
import org.simpmusic.fork.addons.limits.LimitStore
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.pick.RefusedRow
import org.simpmusic.fork.addons.pick.RowPicker
import org.simpmusic.fork.addons.protocol.AddonAddress
import org.simpmusic.fork.addons.protocol.SearchRow
import org.simpmusic.fork.addons.resolve.AddonOptions
import org.simpmusic.fork.addons.resolve.AddonOutcome
import org.simpmusic.fork.addons.resolve.Race
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResolverTest {
    private val net = FakeNet()
    private var clock = 1_000_000L
    private val saved = HashMap<String, LimitMemory>()
    private val store = object : LimitStore {
        override fun load(addonId: String) = saved[addonId]

        override fun save(addonId: String, memory: LimitMemory) {
            saved[addonId] = memory
        }
    }
    private var decoders = Decoders.STEREO_ONLY
    private val resolver by lazy { AddonResolver(net, CoroutineScope(SupervisorJob() + Dispatchers.Default), store, decoders) { clock } }

    private val song = Song("v1", "Blinding Lights", "The Weeknd", 200.0)
    private val one = Addon("1", "https://one.example/SECRETKEY")
    private val two = Addon("2", "https://two.example/SECRETKEY")

    private fun row(id: String, more: String = "") = """{"id":"$id","title":"Blinding Lights","artist":"The Weeknd","duration":200$more}"""

    /** An addon whose rows each answer with the file cdn.<host>/<row id>. */
    private fun addon(host: String, vararg rows: String, delayMs: Long = 0, manifest: String = "", stream: String = "\"format\":\"flac\"") {
        net.json("$host.example/SECRETKEY/manifest.json", """{"id":"$host","name":"Addon $host","resources":["search","stream"]$manifest}""")
        net.json("$host.example/SECRETKEY/search", """{"tracks":[${rows.joinToString()}]}""", delayMs)
        net.on("$host.example/SECRETKEY/stream/") { url ->
            val id = url.substringAfter("/stream/").substringBefore('?')
            FakeNet.Answer(body = """{"url":"https://cdn.example/$host/$id?sig=SIGNED",$stream}""".toByteArray())
        }
    }

    private fun open(vararg addons: Addon, song: Song = this.song, options: AddonOptions = AddonOptions()): AddonOutcome =
        runBlocking { resolver.open(addons.toList(), song, options) }

    private fun AddonOutcome.notes() = reports.flatMap { it.notes }.joinToString()

    @Test
    fun aGoodCopyComesWithItsRealFormat() {
        addon("one", row("a"))
        net.file("cdn.example/one/a", TestFiles.flac(200, rate = 96_000, bits = 24))
        val copy = assertNotNull(open(one).copy)
        assertEquals(listOf<Any?>("1", "a", "flac", 24, 96_000, 200.0, true), listOf(copy.addonId, copy.rowId, copy.format.codec, copy.format.bitDepth, copy.format.sampleRate, copy.durationSec, copy.verified))
        assertEquals("identity", copy.requestHeaders["Accept-Encoding"])
    }

    @Test
    fun noSecretIsEverShown() {
        addon("one", row("a"), stream = "\"error\":\"broken: https://one.example/SECRETKEY/x?sig=SIGNED\"")
        val outcome = open(one)
        val shown = "$one ${outcome.reports} ${outcome.notes()}"
        assertTrue("one.example" in shown && "SECRETKEY" !in shown && "SIGNED" !in shown, shown)
        addon("two", row("a"))
        net.file("cdn.example/two/a", TestFiles.flac(200))
        val copy = assertNotNull(open(two).copy).toString()
        assertTrue("SECRETKEY" !in copy && "SIGNED" !in copy, copy)
    }

    @Test
    fun anAddonsOwnErrorTextIsNotRepeated() {
        addon("one", row("a"), stream = "\"error\":\"key SECRETKEY has run out\"")
        val notes = open(one).notes()
        assertTrue("has no file for it" in notes && "SECRETKEY" !in notes, notes)
    }

    @Test
    fun aCopyOnAnotherServerComesWithoutTheSignIn() {
        addon("one", row("a"), stream = "\"manifest\":\"hls\",\"format\":\"flac\",\"headers\":{\"Authorization\":\"secret\",\"Referer\":\"x\"}")
        net.json("cdn.example/one/a", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS=\"fLaC\"\nhttps://else.example/best")
        net.json("else.example/best", "#EXTM3U\n#EXTINF:200,\na\n#EXT-X-ENDLIST")
        val outcome = open(one)
        assertEquals("https://else.example/best", outcome.copy?.url, outcome.notes())
        assertEquals(mapOf("Referer" to "x"), outcome.copy?.headers)
    }

    @Test
    fun findSpendsNoStreamRequestAndOpenReusesItsSearch() {
        addon("one", row("a"))
        net.file("cdn.example/one/a", TestFiles.flac(200))
        assertEquals(1, runBlocking { resolver.find(listOf(one), song) }.single().matches)
        assertEquals(0, net.count("/stream/"))
        open(one)
        assertEquals(1, net.count("/search"))
    }

    @Test
    fun onlyTheFirstFifteenRowsAreRead() {
        fun rows(good: Int) = Array(40) { i -> if (i == good) row("good") else """{"id":"r$i","title":"Something Else","artist":"Nobody","duration":90}""" }
        addon("one", *rows(3))
        addon("two", *rows(20))
        net.file("cdn.example/one/good", TestFiles.flac(200))
        net.file("cdn.example/two/good", TestFiles.flac(200))
        assertEquals("good", open(one).copy?.rowId)
        assertNull(open(two).copy)
        assertEquals(0, net.count("two.example/SECRETKEY/stream/"))
    }

    @Test
    fun aLossyFileSoldAsLosslessIsRefusedAndTheAddonSetAside() {
        addon("one", row("a"))
        net.file("cdn.example/one/a", TestFiles.mp3(200), "audio/mpeg")
        val outcome = open(one)
        assertNull(outcome.copy)
        assertTrue("said lossless, is mp3" in outcome.notes(), outcome.notes())
        assertNotNull(resolver.setAside(one))

        val asked = net.asked.size
        assertTrue("set aside" in open(one, song = song.copy(id = "v2")).notes())
        assertEquals(asked, net.asked.size)
        clock += 5 * 60_000 + 1
        assertNull(resolver.setAside(one))
    }

    @Test
    fun theNextRowOpensAfterAWrongOneAndTheAddonStays() {
        addon("one", row("video"), row("long"), row("good"))
        net.file("cdn.example/one/video", TestFiles.mp4("mp4a", 200, video = true))
        net.file("cdn.example/one/long", TestFiles.flac(240))
        net.file("cdn.example/one/good", TestFiles.flac(200))
        val outcome = open(one)
        assertEquals("good", outcome.copy?.rowId, outcome.notes())
        assertTrue("a video, not a song" in outcome.notes() && "240 s long" in outcome.notes(), outcome.notes())
        assertNull(resolver.setAside(one))
    }

    @Test
    fun cutsAndPagesAndPlaylistsInDisguiseAreRefused() {
        addon("one", row("cut"), row("page"), row("list"))
        net.file("cdn.example/one/cut", TestFiles.flac(200, size = 700_000))
        net.file("cdn.example/one/page", "<html>Sign in</html>".toByteArray(), "text/html")
        net.file("cdn.example/one/list", "#EXTM3U\n#EXT-X-ENDLIST".toByteArray())
        val notes = open(one).notes()
        listOf("holds at most 28 s", "a web page", "a playlist, not a file").forEach { assertTrue(it in notes, notes) }
    }

    @Test
    fun aHigherAddonWinsATie() {
        val lanes = listOf<suspend () -> String?>({ null }, { "second" }, { "third" })
        assertEquals("second", runBlocking { Race.first(lanes) })
        assertNull(runBlocking { Race.first(listOf<suspend () -> String?>({ null })) })
    }

    @Test
    fun aLoserStillSearchingSendsNoStreamRequest() {
        addon("one", row("a"), delayMs = 400)
        addon("two", row("a"))
        net.file("cdn.example/", TestFiles.flac(200))
        assertEquals("2", open(one, two).copy?.addonId)
        Thread.sleep(700)
        assertEquals(0, net.count("one.example/SECRETKEY/stream"))
    }

    @Test
    fun theRequestLimitSkipsAndIsNoFault() {
        addon("one", row("a"), manifest = ""","limits":{"streamsPerMinute":2}""")
        net.file("cdn.example/", TestFiles.flac(200))
        repeat(2) {
            assertNotNull(open(one).copy)
            resolver.forget(song)
        }
        assertEquals(2, net.count("/stream/"))
        val third = open(one)
        assertTrue(third.limited && "stream limit, free in 60 s" in third.notes(), third.notes())
        assertNull(resolver.setAside(one))
        clock += 60_000
        assertNotNull(open(one).copy)
    }

    @Test
    fun withoutANetworkNoAddonIsAtFault() {
        addon("one", row("a"))
        addon("two", row("a"))
        listOf("one.example", "two.example").forEach { host -> net.on(host) { throw IOException("offline") } }
        repeat(4) { assertTrue(open(one, two).down) }
        assertNull(resolver.setAside(one) ?: resolver.setAside(two))
    }

    @Test
    fun aConnectionLostAfterTheManifestsWereReadBlamesNobody() {
        addon("one", row("a"))
        addon("two", row("a"))
        open(one, two)
        listOf("one.example", "two.example").forEach { host -> net.on(host) { throw IOException("offline") } }
        repeat(4) {
            resolver.forget(song)
            assertTrue(open(one, two).down)
        }
        assertNull(resolver.setAside(one) ?: resolver.setAside(two))
    }

    @Test
    fun aStreamThatCouldNotConnectIsNoFault() {
        addon("one", row("a"))
        net.on("one.example/SECRETKEY/stream/") { throw IOException("lost") }
        repeat(4) {
            resolver.forget(song)
            assertTrue(open(one).down)
        }
        assertNull(resolver.setAside(one))
    }

    @Test
    fun anAddonOutOfReachWhileAnotherAnswersIsAtFault() {
        addon("two")
        net.on("one.example") { throw IOException("gone") }
        repeat(3) {
            assertTrue(open(one, two).down)
            resolver.forget(song)
        }
        assertNotNull(resolver.setAside(one))
        assertNull(resolver.setAside(two))
    }

    @Test
    fun aServersTroubleIsPassingInASearchButNotInAStream() {
        addon("one", row("a"))
        net.on("one.example/SECRETKEY/stream/") { FakeNet.Answer(503) }
        assertFalse(open(one).down)
        assertEquals(1, net.count("/stream/"))
        resolver.forget(song)
        net.on("one.example/SECRETKEY/search") { FakeNet.Answer(503) }
        assertTrue(open(one).down)
    }

    @Test
    fun tooManyRequestsTeachesTheLimit() {
        addon("one", row("a"))
        net.on("one.example/SECRETKEY/stream/") { FakeNet.Answer(429, headers = mapOf("Retry-After" to "30")) }
        assertTrue(open(one).limited)
        assertEquals(1, net.count("/stream/"))
        assertEquals(1, saved["1"]?.learnedPerMinute)
        assertTrue("free in 30 s" in open(one).notes())
    }

    @Test
    fun uncachedFilesCountForTheHourAcrossRestarts() {
        saved["1"] = LimitMemory(uncached = List(60) { clock - 1000 })
        addon("one", row("a"))
        assertTrue(open(one).limited)
        addon("two", row("a", ",\"cached\":true"), stream = "\"format\":\"flac\",\"cached\":true")
        saved["2"] = LimitMemory(uncached = List(60) { clock - 1000 })
        net.file("cdn.example/", TestFiles.flac(200))
        assertNotNull(open(two).copy)
        assertEquals(60, saved["2"]?.uncached?.size)
    }

    @Test
    fun anUnusableUncachedAnswerCountsForTheHour() {
        addon("one", row("a"), row("b"), stream = "\"format\":\"flac\",\"encrypted\":true")
        assertNull(open(one).copy)
        assertEquals(2, net.count("/stream/"))
        assertEquals(2, saved["1"]?.uncached?.size)
        addon("two", row("a"), stream = "\"format\":\"flac\",\"encrypted\":true,\"cached\":true")
        assertNull(open(two).copy)
        assertEquals(1, net.count("two.example/SECRETKEY/stream/"))
        assertNull(saved["2"])
    }

    @Test
    fun aMissingManifestIsAnErrorOnlyWhereThereWasOne() {
        addon("one", row("a"))
        addon("two", row("a"))
        net.on("/manifest.json") { FakeNet.Answer(404) }
        net.file("cdn.example/", TestFiles.flac(200))
        val known = Addon("1", "https://one.example/SECRETKEY", hasManifest = true)
        repeat(3) { assertNull(open(known).copy) }
        assertEquals(0, net.count("one.example/SECRETKEY/search"))
        assertEquals("the addon doesn't say what it offers right now", resolver.setAside(known)?.why)
        assertEquals("a", open(two).copy?.rowId)
    }

    @Test
    fun aManifestAtTheAddressItselfIsFoundForEverySong() {
        net.on("one.example/SECRETKEY") { url ->
            when {
                "/search" in url -> FakeNet.Answer(body = """{"tracks":[${row("a")}]}""".toByteArray())
                "/stream/" in url -> FakeNet.Answer(body = """{"url":"https://cdn.example/one/a","format":"flac"}""".toByteArray())
                "/manifest.json" in url -> FakeNet.Answer(404)
                else -> FakeNet.Answer(body = """{"id":"one","name":"Here","resources":["search","stream"]}""".toByteArray())
            }
        }
        net.file("cdn.example/", TestFiles.flac(200))
        val found = runBlocking { resolver.discover("https://one.example/SECRETKEY") }
        assertEquals("Here", found.manifest.name)
        assertEquals("a", open(Addon("1", found.address, hasManifest = found.hasManifest)).copy?.rowId)
        assertTrue(found.hasManifest)
    }

    @Test
    fun aManifestInAnotherFileIsNotMissedLater() {
        addon("one", row("a"))
        net.on("/manifest.json") { FakeNet.Answer(404) }
        net.json("one.example/SECRETKEY/addon.json", """{"id":"one","name":"Named"}""")
        net.file("cdn.example/", TestFiles.flac(200))
        val found = runBlocking { resolver.discover("https://one.example/SECRETKEY/addon.json") }
        assertEquals("Named" to false, found.manifest.name to found.hasManifest)
        assertEquals("a", open(Addon("1", found.address, hasManifest = found.hasManifest)).copy?.rowId)
    }

    @Test
    fun aMissingManifestIsAnErrorOnceOneWasSeen() {
        addon("one", row("a"))
        net.file("cdn.example/", TestFiles.flac(200))
        assertNotNull(open(one).copy)
        net.on("/manifest.json") { FakeNet.Answer(404) }
        clock += 11 * 60_000
        resolver.forget(song)
        val later = open(one)
        assertNull(later.copy)
        assertTrue("doesn't say what it offers" in later.notes(), later.notes())
    }

    @Test
    fun aRowsOwnLinkIsUsedWhenThereIsNoStream() {
        addon("one", row("a", ",\"format\":\"FLAC\",\"streamURL\":\"https://cdn.example/direct\""))
        net.on("one.example/SECRETKEY/stream/") { FakeNet.Answer(404) }
        net.file("cdn.example/direct", TestFiles.flac(200))
        assertEquals("https://cdn.example/direct", open(one).copy?.url)
    }

    @Test
    fun aRefusedCopyMakesWayForTheNextUpToFour() {
        addon("one", row("a"), row("b"), row("c"))
        net.file("cdn.example/", TestFiles.flac(200))
        val seen = (1..3).map { open(one).copy!!.also { resolver.refuse(song, it, Refusal("no match", wrongFile = true)) }.rowId }
        assertEquals(listOf("a", "b", "c"), seen)
        assertNull(open(one).copy)
        resolver.forget(song)
        resolver.retry(one)
        assertEquals("a", open(one).copy?.rowId)
    }

    @Test
    fun aLossyCopyMustBeWellOverYouTube() {
        addon("one", row("a"), stream = "\"format\":\"MP3 320 kbps\"")
        net.file("cdn.example/", TestFiles.mp3(200), "audio/mpeg")
        assertEquals("mp3", open(one).copy?.format?.codec)
        assertNull(open(one, options = AddonOptions(youtubeKbps = 256)).copy)
        assertNull(open(one, options = AddonOptions(minRank = 1)).copy)
    }

    @Test
    fun atmosOnlyWhenWantedAndDecodable() {
        val rows = arrayOf(row("dolby", ",\"atmos\":true"), row("plain"))
        addon("one", *rows)
        net.on("one.example/SECRETKEY/stream/dolby") { FakeNet.Answer(body = """{"url":"https://cdn.example/dolby.m4a","codec":"eac3"}""".toByteArray()) }
        net.file("cdn.example/", TestFiles.flac(200))
        net.file("cdn.example/dolby", TestFiles.mp4("ec-3", 200), "audio/mp4")
        val wanted = AddonOptions(atmos = true)
        assertEquals("plain", open(one, options = wanted).copy?.rowId)
        assertEquals(0, net.count("atmos=true"))

        val phone = AddonResolver(net, CoroutineScope(SupervisorJob()), store, { true }) { clock }
        val copy = runBlocking { phone.open(listOf(one), song, wanted) }.copy
        assertEquals("dolby" to true, copy?.rowId to copy?.format?.atmos)
        assertTrue(net.asked.any { "/stream/dolby" in it.url && "atmos=true" in it.url })
        assertEquals("plain", runBlocking { phone.open(listOf(one), song) }.copy?.rowId)
    }

    @Test
    fun anAtmosRowOfAnotherSongIsNotOpenedForItsCode() {
        val code = "USUG11904206"
        val other = """{"id":"other","title":"Save Your Tears","artist":"The Weeknd","duration":200,"isrc":"$code","atmos":true}"""
        val rows = Json.parseToJsonElement("[$other,${row("right", ",\"isrc\":\"$code\",\"atmos\":true")}]").jsonArray.map { SearchRow.read(it.jsonObject) }
        val picked = RowPicker.pick(rows, song.copy(isrc = code), 5.0, atmos = true)
        assertEquals(listOf("right"), picked.open.map { it.id })
        assertEquals(listOf(RefusedRow("other", "not this song")), picked.refused)
    }

    @Test
    fun aBadAtmosFileLeavesTheStereoRow() {
        addon("one", row("dolby", ",\"atmos\":true"), row("plain"))
        net.on("one.example/SECRETKEY/stream/dolby") { FakeNet.Answer(body = """{"url":"https://cdn.example/dolby.m4a","codec":"eac3"}""".toByteArray()) }
        net.file("cdn.example/", TestFiles.flac(200))
        decoders = Decoders { true }
        val outcome = open(one, options = AddonOptions(atmos = true))
        assertEquals("plain", outcome.copy?.rowId, outcome.notes())
        assertTrue("said Atmos, is flac" in outcome.notes(), outcome.notes())
    }

    @Test
    fun threeFaultsInARowSetAnAddonAside() {
        net.on("one.example") { FakeNet.Answer(503) }
        repeat(2) { open(one) }
        assertNull(resolver.setAside(one))
        open(one)
        assertEquals("server error (503)", resolver.setAside(one)?.why)
    }

    @Test
    fun downloadsAreLeftToAddonsThatAllowThem() {
        addon("one", row("a"), manifest = ""","allowDownloads":false""")
        assertTrue("allows no downloads" in open(one, options = AddonOptions(forDownload = true)).notes())
    }

    @Test
    fun aKeyInTheQueryGoesWithEveryRequest() = runBlocking {
        net.json("query.example/a/manifest.json?key=K/", """{"id":"x","name":"Query"}""")
        for (pasted in listOf("https://query.example/a/manifest.json?key=K/", "https://query.example/a/?key=K/")) {
            val found = resolver.discover(pasted)
            assertEquals("Query" to "https://query.example/a?key=K/", found.manifest.name to found.address)
        }
        val search = AddonAddress.endpoint("https://query.example/a?key=K", listOf("search"), listOf("q" to "x"))
        assertEquals("https://query.example/a/search?key=K&q=x", search)
        assertTrue(AddonAddress.same("https://query.example/a/manifest.json?key=K", "https://QUERY.example/a?key=K"))
        assertFalse(AddonAddress.same("https://query.example/a?key=K", "https://query.example/a?key=L"))
    }

    @Test
    fun discovery() = runBlocking {
        addon("one")
        assertEquals("Addon one", resolver.discover(" https://one.example/SECRETKEY/manifest.json ").manifest.name)
        assertTrue(resolver.discover("https://ONE.example/SECRETKEY/manifest.json").hasManifest)
        assertEquals("https://one.example/SECRETKEY", resolver.discover("https://one.example/SECRETKEY/").address)
        val code = java.util.Base64.getEncoder().encodeToString("""{"url":"https://one.example/SECRETKEY"}""".toByteArray())
        assertEquals("https://one.example/SECRETKEY", resolver.discover("some-app-addon://$code").address)

        net.json("bare.example/search", """{"tracks":[]}""")
        assertEquals("bare.example", resolver.discover("https://bare.example").manifest.name)
        assertFalse(resolver.discover("https://bare.example").hasManifest)

        net.json("own.example/manifest.json", """{"id":"x","name":"x","someAppAuth":"yes"}""")
        net.json("open.example/manifest.json", """{"id":"x","name":"Open","otherAppAuth":false,"someauth":true,"settings":[{"key":"x","innerAuth":true}]}""")
        assertEquals("Open", resolver.discover("https://open.example").manifest.name)
        net.on("signed.example") { FakeNet.Answer(status = 401, headers = mapOf("WWW-Authenticate" to "SomeApp realm=\"x\"")) }
        assertEquals("only works in its own app", assertFailsWith<AddonFailure> { resolver.discover("https://signed.example") }.message)
        net.on("login.example") { FakeNet.Answer(status = 401, headers = mapOf("WWW-Authenticate" to "Bearer realm=\"x\"")) }
        assertFalse("own app" in assertFailsWith<AddonFailure> { resolver.discover("https://login.example") }.message!!)
        assertEquals("only works in its own app", assertFailsWith<AddonFailure> { resolver.discover("https://own.example") }.message)
        assertEquals("not https", assertFailsWith<AddonFailure> { resolver.discover("http://one.example/x") }.message)
        assertFalse(assertFailsWith<AddonFailure> { resolver.discover("https://nobody.example/SECRETKEY") }.message!!.contains("SECRETKEY"))
    }
}
