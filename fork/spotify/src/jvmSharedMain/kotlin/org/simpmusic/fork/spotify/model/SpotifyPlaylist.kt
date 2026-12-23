package org.simpmusic.fork.spotify.model

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val ownerId: String? = null,
    val ownerName: String? = null,
    val imageUrl: String? = null,
    val collaborative: Boolean = false,
) {
    val isLikedSongs: Boolean get() = id == LIKED_SONGS

    companion object {
        /** Liked Songs isn't a playlist to Spotify; the app shows it as one under this id. */
        const val LIKED_SONGS = "liked"
    }
}
