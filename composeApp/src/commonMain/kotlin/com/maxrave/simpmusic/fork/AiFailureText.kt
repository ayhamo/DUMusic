/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.fork.AiFailureNotice
import com.maxrave.domain.fork.AiTranslationFailure
import com.maxrave.domain.manager.DataStoreManager
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.ai_translation_failed
import simpmusic.composeapp.generated.resources.ai_translation_limit
import simpmusic.composeapp.generated.resources.ai_translation_rejected
import simpmusic.composeapp.generated.resources.ai_translation_unreachable

/** The text to show for [failure], or null when there is nothing new to say. */
suspend fun AiFailureNotice.textFor(
    failure: AiTranslationFailure,
    settings: DataStoreManager,
): String? {
    if (!isNew(failure, settings)) return null
    return when (failure) {
        AiTranslationFailure.NOTHING_TO_TRANSLATE -> null
        AiTranslationFailure.REJECTED -> getString(Res.string.ai_translation_rejected)
        AiTranslationFailure.LIMIT -> getString(Res.string.ai_translation_limit)
        AiTranslationFailure.UNREACHABLE -> getString(Res.string.ai_translation_unreachable)
        AiTranslationFailure.FAILED -> getString(Res.string.ai_translation_failed)
    }
}
