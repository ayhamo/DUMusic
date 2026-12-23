package org.simpmusic.fork.spotify.developer

import kotlinx.serialization.Serializable

/** A connection to Spotify through the user's own developer app. Holds tokens: store it privately and never log it. */
@Serializable
data class Connection(
    val clientId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val userId: String,
    val userName: String,
    /** Spotify stopped accepting it; only connecting again helps. */
    val ended: Boolean = false,
) {
    override fun toString() = "Connection(user=$userName, ended=$ended)"
}

interface ConnectionStore {
    suspend fun load(): Connection?

    /** Null forgets it. */
    suspend fun save(connection: Connection?)
}
