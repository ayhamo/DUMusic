/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.fork.AiTranslationFailure
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.ai_translation_failed
import simpmusic.composeapp.generated.resources.ai_translation_limit
import simpmusic.composeapp.generated.resources.ai_translation_rejected
import simpmusic.composeapp.generated.resources.ai_translation_unreachable

/**
 * Tells the user why AI lyrics are missing. Every song asks the AI again, so the same reason is shown
 * once, until a translation works or the AI settings change.
 */
class AiFailureNotice {
    private val shown = mutableSetOf<AiTranslationFailure>()
    private var shownFor: Int? = null

    fun worked() = shown.clear()

    /** The text to show for [failure], or null when there is nothing new to say. */
    suspend fun textFor(
        failure: AiTranslationFailure,
        settings: DataStoreManager,
    ): String? {
        if (!isNew(failure, settings.aiSetup())) return null
        return when (failure) {
            AiTranslationFailure.NOTHING_TO_TRANSLATE -> null
            AiTranslationFailure.REJECTED -> getString(Res.string.ai_translation_rejected)
            AiTranslationFailure.LIMIT -> getString(Res.string.ai_translation_limit)
            AiTranslationFailure.UNREACHABLE -> getString(Res.string.ai_translation_unreachable)
            AiTranslationFailure.FAILED -> getString(Res.string.ai_translation_failed)
        }
    }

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
