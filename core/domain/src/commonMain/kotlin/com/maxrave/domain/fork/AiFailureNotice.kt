/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first

/**
 * Decides when the user is told why AI lyrics are missing. Every song asks the AI again, so the same reason is
 * told once, until a translation works or the AI settings change.
 */
class AiFailureNotice {
    private val shown = mutableSetOf<AiTranslationFailure>()
    private var shownFor: Int? = null

    fun worked() = shown.clear()

    /** Whether [failure] is worth telling, now that [settings] are what the request was made with. */
    suspend fun isNew(
        failure: AiTranslationFailure,
        settings: DataStoreManager,
    ): Boolean = isNew(failure, settings.aiSetup())

    /** [setup] stands for the AI settings the request was made with. */
    internal fun isNew(
        failure: AiTranslationFailure,
        setup: Int,
    ): Boolean {
        if (failure == AiTranslationFailure.NOTHING_TO_TRANSLATE) {
            worked() // the AI did answer
            return false
        }
        if (setup != shownFor) shown.clear()
        shownFor = setup
        return shown.add(failure)
    }
}

/** Changes with every AI setting; a hash, so the key itself is not kept here. */
private suspend fun DataStoreManager.aiSetup(): Int =
    listOf(aiProviderAndKey.first(), customModelId.first(), customOpenAIBaseUrl.first(), customOpenAIHeaders.first()).hashCode()
