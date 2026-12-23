package com.maxrave.domain.data.model.metadata

import kotlinx.serialization.Serializable

/** Where a duet's line stands. Saved by name inside the lyrics' JSON; never rename one. */
@Serializable
enum class LineSide {
    LEFT,
    RIGHT,

    /** Everyone together. */
    CENTER,
}
