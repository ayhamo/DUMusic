package org.simpmusic.fork.spotify.web

/** Reads the playlist id out of a pasted Spotify link or address. */
object PlaylistLink {
    private val WebLink = Regex("""https?://(?:[\w-]+\.)*spotify\.com/(?:[^?#]*/)?playlist/([A-Za-z0-9]{22})(?:[/?#].*)?""", RegexOption.IGNORE_CASE)
    private val Address = Regex("""spotify:playlist:([A-Za-z0-9]{22})""")

    fun idIn(text: String): String? =
        (WebLink.matchEntire(text.trim()) ?: Address.matchEntire(text.trim()))?.groupValues?.get(1)
}
