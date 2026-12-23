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
package fork.analysis.apple

import fork.automix.plan.ForkV2Json
import java.io.IOException
import java.net.URLEncoder
import java.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.match.SameSong

/**
 * Finds a song and its analysis in Apple Music's public catalogue, with the token every visitor of music.apple.com
 * gets; no account. Off until the user turns it on. Blocking.
 */
class AppleMusic(private val client: OkHttpClient) {
    private var token: String? = null
    private var quietUntil = 0L
    private var quietMs = FIRST_QUIET_MS

    /** Null: Apple has no analysis of this song. Throws an [IOException] when Apple can't be asked now. */
    @Synchronized
    fun find(song: Song): AppleSong? {
        if (System.currentTimeMillis() < quietUntil) throw IOException("Apple Music asked for fewer requests")
        val found = (song.isrc?.let { byIsrc(it, song.durationSec) }) ?: bySearch(song) ?: return null
        val rows = rows(ask("audio-analysis?ids=${encoded(found.id)}"))
        val attributes = rows.firstOrNull { it["id"]?.toString() == found.id }?.get("attributes") as? Map<*, *> ?: return null
        return AppleSong.of(found.id, found.durationSec ?: return null, attributes)
    }

    private fun byIsrc(isrc: String, durationSec: Double?): SameSong.Row? {
        val songs = rows(ask("songs?filter%5Bisrc%5D=${encoded(isrc.uppercase())}")).mapNotNull(::songOf)
        return if (durationSec == null) songs.firstOrNull() else songs.minByOrNull { kotlin.math.abs((it.durationSec ?: 0.0) - durationSec) }
    }

    private fun bySearch(song: Song): SameSong.Row? {
        val answer = ask("search?term=${encoded("${song.title} ${song.artist}".trim())}&types=songs&limit=10")
        val songs = (answer["results"] as? Map<*, *>)?.get("songs") as? Map<*, *> ?: return null
        return SameSong.of(song, rows(songs).mapNotNull(::songOf))
    }

    private fun songOf(row: Map<*, *>): SameSong.Row? {
        val a = row["attributes"] as? Map<*, *> ?: return null
        return SameSong.Row(
            id = row["id"]?.toString() ?: return null,
            title = a["name"] as? String ?: "",
            artist = a["artistName"] as? String ?: "",
            album = a["albumName"] as? String,
            durationSec = (a["durationInMillis"] as? Number)?.let { it.toDouble() / 1000 },
            explicit = (a["contentRating"] as? String)?.let { it == "explicit" },
        )
    }

    private fun rows(answer: Map<*, *>) = (answer["data"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()

    private fun ask(path: String, again: Boolean = true): Map<*, *> {
        val key = token ?: freshToken().also { token = it }
        val request = Request.Builder().url(CATALOGUE + path).header("Authorization", "Bearer $key").header("Origin", SITE).build()
        client.newCall(request).execute().use { answer ->
            when {
                answer.code == 401 && again -> token = null
                answer.code == 429 -> {
                    val asked = answer.header("Retry-After")?.toLongOrNull()?.times(1000)
                    quietUntil = System.currentTimeMillis() + (asked ?: quietMs)
                    quietMs = minOf(quietMs * 2, LONGEST_QUIET_MS)
                    throw IOException("Apple Music asked for fewer requests")
                }
                answer.code == 404 -> return emptyMap<String, Any>()
                !answer.isSuccessful -> throw IOException("Apple Music answered ${answer.code}")
                else -> {
                    quietMs = FIRST_QUIET_MS
                    return ForkV2Json.parse(answer.body.string()) as? Map<*, *> ?: throw IOException("Apple Music's answer can't be read")
                }
            }
        }
        return ask(path, again = false)
    }

    /** The web player's own token, out of its script. */
    private fun freshToken(): String {
        val script = SCRIPT.find(page(SITE))?.value ?: throw IOException("Apple Music's page has changed")
        val tokens = TOKEN.findAll(page(SITE + script)).map { it.value }.toList()
        return tokens.firstOrNull { "AMPWebPlay" in String(Base64.getUrlDecoder().decode(it.split('.')[1])) }
            ?: throw IOException("Apple Music's page has no token")
    }

    private fun page(url: String): String =
        client.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException("Apple Music answered ${it.code}")
            it.body.string()
        }

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private companion object {
        const val SITE = "https://music.apple.com"
        const val CATALOGUE = "https://amp-api.music.apple.com/v1/catalog/us/"
        const val FIRST_QUIET_MS = 5 * 60_000L
        const val LONGEST_QUIET_MS = 60 * 60_000L
        val SCRIPT = Regex("""/assets/index~[^/"]+\.js""")
        val TOKEN = Regex("""eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
    }
}
