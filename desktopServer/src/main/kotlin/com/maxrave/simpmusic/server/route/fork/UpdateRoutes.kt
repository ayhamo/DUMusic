/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.ForkUpdateState
import com.maxrave.domain.fork.ForkUpdater
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.server.http.inBackground
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.server.application.call
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.Serializable
import org.simpmusic.fork.portable.afterPortableStart

/** [version] is empty and [percent] is 0 where the [step] has none. */
@Serializable
internal data class ForkUpdateDto(
    val step: String,
    val version: String,
    val percent: Int,
)

internal fun ForkUpdateState.toDto(): ForkUpdateDto =
    when (this) {
        ForkUpdateState.Idle -> ForkUpdateDto("idle", "", 0)
        ForkUpdateState.Checking -> ForkUpdateDto("checking", "", 0)
        ForkUpdateState.Newest -> ForkUpdateDto("newest", "", 0)
        is ForkUpdateState.Downloading -> ForkUpdateDto("downloading", version, percent)
        is ForkUpdateState.Ready -> ForkUpdateDto("ready", version, 0)
        ForkUpdateState.Failed -> ForkUpdateDto("failed", "", 0)
    }

internal fun Route.updateRoutes(
    scope: CoroutineScope,
    updater: ForkUpdater?,
    settings: DataStoreManager,
) {
    route("/fork/updates") {
        // Null where there is nothing to update from: outside the portable app.
        get("/state") { call.respondJson(updater?.state?.value?.toDto()) }
        postCommand("/check") { updater?.check() }
        // The window is there and this server answers it.
        postCommand("/started") { scope.inBackground("After the start") { afterPortableStart(updater, settings) } }
    }
}
