package com.maxrave.media3.fork.own

import com.maxrave.common.fork.isOwnSong
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.play.LoadAhead

/** Waits until own song [id] is here whole, when the user wants the next songs loaded early. Nothing for other songs. */
internal suspend fun loadOwnSongAhead(id: String) {
    if (isOwnSong(id)) GlobalContext.get().get<LoadAhead>().prepare(id)
}
