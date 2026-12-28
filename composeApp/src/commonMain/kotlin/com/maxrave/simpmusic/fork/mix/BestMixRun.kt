/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_restored
import simpmusic.composeapp.generated.resources.automix_ov_sort_mixing

/** Best Mix, to its end also when the screen that asked goes. Says what it did. */
internal suspend fun QueueUndo.sortBest(handler: MediaPlayerHandler): Said? {
    var said: Said? = null
    change { said = sorted(BestMix.sort(handler)) }.join()
    return said
}

/** The order from before Best Mix. */
internal suspend fun QueueUndo.restoreOrder(handler: MediaPlayerHandler): Restored {
    var done = false
    change { done = BestMix.restore(handler) }.join()
    return if (done) Restored(true, say(Res.string.automix_ov_restored)) else Restored(false, say(Res.string.automix_ov_sort_mixing))
}

internal class Restored(val done: Boolean, val said: Said)
