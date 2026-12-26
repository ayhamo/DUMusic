/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/** Why the AI returned no translation, sorted by what the user can do about it. */
enum class AiTranslationFailure {
    /** Already in the wanted language, or no words in it: nothing went wrong. */
    NOTHING_TO_TRANSLATE,

    /** The provider refused the key or the model: fixed in Settings. */
    REJECTED,

    /** Too many requests, or no credit left. */
    LIMIT,

    /** No answer from the provider at all. */
    UNREACHABLE,

    FAILED,
    ;

    companion object {
        /** The failure an [AiTranslationException] named in its message. */
        fun of(message: String?): AiTranslationFailure = entries.firstOrNull { it.name == message } ?: FAILED
    }
}

/** Its message is only the failure's name, so it can be logged and passed on without the key in it. */
class AiTranslationException(
    failure: AiTranslationFailure,
    cause: Throwable? = null,
) : Exception(failure.name, cause)
