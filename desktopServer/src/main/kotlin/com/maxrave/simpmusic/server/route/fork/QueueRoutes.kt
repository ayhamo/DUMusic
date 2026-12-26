/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.HOME_RETRY_PAUSES
import com.maxrave.domain.repository.AnalyticsRepository
import com.maxrave.simpmusic.server.bridge.fork.QueueTools
import com.maxrave.simpmusic.server.bridge.fork.SavedQueueIdDto
import com.maxrave.simpmusic.server.bridge.fork.SortPageDto
import com.maxrave.simpmusic.server.bridge.fork.WrappedYearDto
import com.maxrave.simpmusic.server.bridge.fork.wrappedYear
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.server.request.receiveText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

internal fun Route.queueRoutes(
    tools: QueueTools,
    analytics: AnalyticsRepository,
) {
    get("/fork/queue") { call.respondJson(tools.read()) }
    postCommand("/fork/queue/undo") { tools.undo() }
    postCommand("/fork/queue/save") { tools.save() }
    postCommand("/fork/queue/play") { body -> tools.play(body.decodeBody<SavedQueueIdDto>().id) }
    postCommand("/fork/queue/delete") { body -> tools.delete(body.decodeBody<SavedQueueIdDto>().id) }
    post("/fork/queue/sort") { call.respondJson(tools.sort(call.receiveText().decodeBody<SortPageDto>())) }
    get("/fork/queue/wrapped") { call.respondJson(WrappedYearDto(analytics.wrappedYear())) }
    // How long to wait before each new try, in milliseconds, for a Home that did not load.
    get("/fork/queue/home-pauses") { call.respondJson(HOME_RETRY_PAUSES.map { it.inWholeMilliseconds }) }
}
