/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.library

import java.text.Normalizer
import java.util.Locale

private val MARKS = Regex("\\p{M}+")
private val SPACES = Regex("\\s+")

/** [this] for comparing: no case, accents or extra spaces, so "Beyoncé" is found by "beyonce". */
internal fun String.folded(): String = if (isPlain()) lowercase(Locale.ROOT).trim() else foldedFully()

/** Only signs that folding changes to lower case at most, and no two spaces in a row. */
private fun String.isPlain(): Boolean {
    var afterSpace = false
    for (sign in this) {
        if (sign !in ' '..'~' || (sign == ' ' && afterSpace)) return false
        afterSpace = sign == ' '
    }
    return true
}

/** What [folded] gives for any text. Keys of albums and artists are made of it, so both ways must agree. */
internal fun String.foldedFully(): String =
    Normalizer.normalize(this, Normalizer.Form.NFKD).replace(MARKS, "").lowercase(Locale.ROOT).replace(SPACES, " ").trim()
