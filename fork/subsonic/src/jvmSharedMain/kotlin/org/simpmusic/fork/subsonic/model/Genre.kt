package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Genre(@SerialName("value") val name: String, val songCount: Int = 0, val albumCount: Int = 0)
