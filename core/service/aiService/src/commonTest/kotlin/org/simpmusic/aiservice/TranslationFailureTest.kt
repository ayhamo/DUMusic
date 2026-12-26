/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.aiservice

import com.aallam.openai.api.exception.AuthenticationException
import com.aallam.openai.api.exception.GenericIOException
import com.aallam.openai.api.exception.InvalidRequestException
import com.aallam.openai.api.exception.OpenAIError
import com.aallam.openai.api.exception.OpenAIErrorDetails
import com.aallam.openai.api.exception.RateLimitException
import com.maxrave.domain.data.model.taste.TasteException
import com.maxrave.domain.fork.AiTranslationException
import com.maxrave.domain.fork.AiTranslationFailure
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TranslationFailureTest {
    private fun sorted(error: Throwable) = AiTranslationFailure.of(translationFailure(error).message)

    @Test
    fun aRefusedKeyOrModelPointsToSettings() {
        assertEquals(AiTranslationFailure.REJECTED, sorted(AuthenticationException(401, OpenAIError(null), null)))
        assertEquals(AiTranslationFailure.REJECTED, sorted(InvalidRequestException(404, OpenAIError(null), null)))
        assertEquals(AiTranslationFailure.REJECTED, sorted(TasteException(TasteException.Kind.NOT_CONFIGURED)))
    }

    @Test
    fun limitsAndLostConnectionsAreToldApart() {
        assertEquals(AiTranslationFailure.LIMIT, sorted(RateLimitException(429, OpenAIError(null), null)))
        assertEquals(AiTranslationFailure.UNREACHABLE, sorted(GenericIOException(null)))
        assertEquals(AiTranslationFailure.FAILED, sorted(IllegalStateException("odd answer")))
    }

    @Test
    fun theProvidersOwnWordsAreLeftOut() {
        val details = OpenAIErrorDetails(null, "Incorrect API key provided: secret", null, null, null)
        assertEquals("REJECTED", translationFailure(AuthenticationException(401, OpenAIError(details), null)).message)
    }

    @Test
    fun sortedFailuresAndCancellationsPassThrough() {
        val sameLanguage = AiTranslationException(AiTranslationFailure.NOTHING_TO_TRANSLATE)
        val cancelled = CancellationException("stopped")
        assertSame(sameLanguage, translationFailure(sameLanguage))
        assertSame(cancelled, translationFailure(cancelled))
    }
}
