/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** A text of the overview that isn't in the user's language yet. */
internal sealed interface Said {
    data class Plain(val text: String) : Said

    /** [args] may be texts of this kind too. */
    data class Of(val text: StringResource, val args: List<Any>) : Said

    data class Joined(val parts: List<Said>, val between: String) : Said
}

internal fun say(text: StringResource, vararg args: Any): Said = Said.Of(text, args.toList())

internal fun List<Said>.joined(between: String = " · "): Said = singleOrNull() ?: Said.Joined(this, between)

@Composable
internal fun Said.text(): String =
    when (this) {
        is Said.Plain -> text
        is Said.Of -> stringResource(text, *args.map { if (it is Said) it.text() else it }.toTypedArray())
        is Said.Joined -> parts.map { it.text() }.joinToString(between)
    }

/** The same outside the screen. */
internal suspend fun Said.load(): String =
    when (this) {
        is Said.Plain -> text
        is Said.Of -> getString(text, *args.map { if (it is Said) it.load() else it }.toTypedArray())
        is Said.Joined -> parts.map { it.load() }.joinToString(between)
    }
