/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.AiFailureNotice
import com.maxrave.domain.fork.AiTranslationFailure
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.utils.Resource
import com.maxrave.simpmusic.server.http.ServerEvent
import com.maxrave.simpmusic.server.http.ToastDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** Has the app say why the AI translated nothing, by the name of the [AiTranslationFailure]. */
internal class AiFailures(private val settings: DataStoreManager) {
    private val notice = AiFailureNotice()
    private val told = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 4)
    val toasts: Flow<ServerEvent> = told

    suspend fun hear(answer: Resource<Lyrics>?) {
        if (answer is Resource.Success) return notice.worked()
        val failure = AiTranslationFailure.of(answer?.message)
        if (notice.isNew(failure, settings)) told.tryEmit(ToastDto("ai_translation", failure.name))
    }
}
