/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.AiFailureNotice
import com.maxrave.domain.fork.AiTranslationFailure
import com.maxrave.domain.fork.addons.PlayingQuality
import com.maxrave.domain.fork.addons.badgeWith
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.utils.Resource
import com.maxrave.simpmusic.server.http.ComingCopyDto
import com.maxrave.simpmusic.server.http.PlayingQualityDto
import com.maxrave.simpmusic.server.http.ToastDto
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.portable.PortableFolder

internal fun PlayingQuality.toDto(format: NewFormatEntity?) =
    PlayingQualityDto(videoId, badgeWith(format), looking, fromAddon = addonId != null, details, changeable, coming?.let { ComingCopyDto(it.step, it.lossless) })

/** The person's own, not one inside the app's folder. */
internal fun downloadsFolder(): String = File(PortableFolder.userHome, "Downloads").path

/** Tells the app why a song has no AI translation. */
internal class AiFailures(private val dataStore: DataStoreManager) {
    private val notice = AiFailureNotice()
    private val turn = Mutex()
    private val _toasts = MutableSharedFlow<ToastDto>(extraBufferCapacity = 4)
    val toasts = _toasts.asSharedFlow()

    /** The translation [answer] holds, or null and a word to the user. */
    suspend fun check(answer: Resource<Lyrics>?): Lyrics? =
        turn.withLock {
            val translated = answer?.data.takeIf { answer is Resource.Success }
            if (translated != null) {
                notice.worked()
            } else if (answer != null) {
                val failure = AiTranslationFailure.of(answer.message)
                if (notice.isNew(failure, dataStore)) _toasts.tryEmit(ToastDto("ai_${failure.name.lowercase()}"))
            }
            translated
        }
}
