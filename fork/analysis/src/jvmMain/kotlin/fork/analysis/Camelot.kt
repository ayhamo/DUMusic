/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

private val NOTES = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)

/** The Camelot code of a key such as "F# minor" or "Bb major", for an analysis that has only the name; null for anything else. */
internal fun camelotOf(key: String?): String? {
    val (note, mode) = key?.trim()?.split(' ')?.takeIf { it.size == 2 } ?: return null
    val minor = mode.equals("minor", ignoreCase = true)
    if (!minor && !mode.equals("major", ignoreCase = true)) return null
    val white = NOTES[note.take(1).uppercase()] ?: return null
    val at =
        when (note.drop(1)) {
            "" -> white
            "#", "♯" -> white + 1
            "b", "♭" -> white + 11
            else -> return null
        } % 12
    // a fifth up is one further round the wheel, where C major is 8 and shares its number with A minor
    val fifths = (if (minor) at + 3 else at) * 7 % 12
    return "${(fifths + 7) % 12 + 1}${if (minor) "A" else "B"}"
}
