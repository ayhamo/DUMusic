package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.BlankAsNull

@Serializable
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    @Serializable(BlankAsNull::class) val homePageUrl: String? = null,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
)
