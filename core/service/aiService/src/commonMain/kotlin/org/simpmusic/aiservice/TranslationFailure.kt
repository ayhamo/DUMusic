/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.aiservice

import com.aallam.openai.api.exception.OpenAIAPIException
import com.aallam.openai.api.exception.OpenAIIOException
import com.maxrave.domain.data.model.taste.TasteException
import com.maxrave.domain.fork.AiTranslationException
import com.maxrave.domain.fork.AiTranslationFailure
import kotlin.coroutines.cancellation.CancellationException

/** [error] sorted by what the user can do about it. A provider may repeat the key in its own message, so that is left out. */
internal fun translationFailure(error: Throwable): Throwable =
    when (error) {
        is CancellationException, is AiTranslationException -> error
        is TasteException -> AiTranslationException(AiTranslationFailure.REJECTED, error) // no model set for this provider
        is OpenAIAPIException -> AiTranslationException(failureOf(error.statusCode), error)
        is OpenAIIOException -> AiTranslationException(AiTranslationFailure.UNREACHABLE, error)
        else -> AiTranslationException(AiTranslationFailure.FAILED, error)
    }

private fun failureOf(statusCode: Int): AiTranslationFailure =
    when (statusCode) {
        400, 401, 403, 404 -> AiTranslationFailure.REJECTED
        402, 429 -> AiTranslationFailure.LIMIT
        else -> AiTranslationFailure.FAILED
    }
