/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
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
internal fun String.folded(): String =
    Normalizer.normalize(this, Normalizer.Form.NFKD).replace(MARKS, "").lowercase(Locale.ROOT).replace(SPACES, " ").trim()
