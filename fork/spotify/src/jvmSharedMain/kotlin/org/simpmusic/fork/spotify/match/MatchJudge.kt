/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import kotlin.math.abs

enum class Certainty {
    /** Not looked up yet. */
    Pending,

    /** The same recording. Only these are ever written to an account. */
    Sure,

    /** Probably. The app can play it, and the user can confirm or correct it. */
    Unsure,

    /** Looked up and not found. */
    None,
}

internal class Verdict(val certainty: Certainty, val best: Recording? = null, val candidates: List<Recording> = emptyList())

/**
 * Decides which search result is the wanted song.
 *
 * Sure means: same artist, same name, same version, and a length within 3 seconds (2 for a remaster against the
 * original). Without a known length, the first result that fits everything else. A wrong like is visible on the
 * user's account, so anything less is unsure. Follows Prism's TrackMatcher (GPL-3.0), changed for DUMusic, 2026.
 */
internal object MatchJudge {
    const val SAME_LENGTH_MS = 3_000L
    private const val SAME_LENGTH_REMASTER_MS = 2_000L
    private const val SIMILAR = 0.6

    fun judge(wanted: Recording, results: List<Recording>): Verdict {
        val target = Traits(wanted)
        val compared = results.distinctBy { it.id }.map { Comparison(target, it) }
        val possible = compared.filter { it.similarName && it.sameArtist && !it.isKnockOff && !it.tooShort }

        val exact = possible.filter { it.sameName && it.sameVersion && !it.recording.isVideo }
        val byLength = exact.filter { it.lengthOff != null }.minWithOrNull(
            compareBy({ !it.lengthFits }, { it.hasOtherGuests }, { !it.sameNumbers }, { it.lengthOff }, { !it.sameMaster }, { it.recording.explicit != wanted.explicit }),
        )
        if (byLength != null) return verdict(byLength, possible, sure = byLength.lengthFits)
        val plain = exact.filter { it.sameMaster && !it.hasOtherNotes }.minByOrNull { it.hasOtherGuests }
        if (plain != null) return verdict(plain, possible, sure = true)

        val closest = possible.minWithOrNull(
            compareBy({ !it.sameName }, { !it.sameVersion }, { !it.lengthFits }, { it.recording.isVideo }, { it.hasOtherGuests }, { it.lengthOff ?: Long.MAX_VALUE }),
        )
        if (closest != null) return verdict(closest, possible, sure = false)

        // The right song under another name for the artist ("Ye", or a name in another script).
        val otherArtist = compared.firstOrNull { it.sameName && it.sameVersion && !it.tooShort && !it.recording.isVideo }
        return if (otherArtist != null) verdict(otherArtist, listOf(otherArtist), sure = false) else Verdict(Certainty.None)
    }

    private fun verdict(best: Comparison, others: List<Comparison>, sure: Boolean) = Verdict(
        if (sure) Certainty.Sure else Certainty.Unsure,
        best.recording,
        (listOf(best) + others).map { it.recording }.distinctBy { it.id }.take(3),
    )

    private class Traits(val recording: Recording) {
        val title = SongTitle(recording.title)
        val artists = ArtistNames.all(recording.artists)
    }

    private class Comparison(wanted: Traits, val recording: Recording) {
        private val found = Traits(recording)

        val sameName = found.title.name == wanted.title.name
        val similarName = sameName || likeness(found.title.name, wanted.title.name) >= SIMILAR
        val sameArtist = found.artists.any { it in wanted.artists }
        val sameVersion = found.title.versions == wanted.title.versions &&
            (found.title.remasterYear == null || wanted.title.remasterYear == null || found.title.remasterYear == wanted.title.remasterYear) &&
            (found.title.numbers.isEmpty() || wanted.title.numbers.isEmpty() || found.title.numbers == wanted.title.numbers)
        val sameNumbers = found.title.numbers == wanted.title.numbers
        val sameMaster = found.title.isRemaster == wanted.title.isRemaster
        val isKnockOff = (found.title.versions - wanted.title.versions).any { it in SongTitle.KnockOffs }
        val hasOtherNotes = (found.title.otherNotes - wanted.title.otherNotes - wanted.title.name.split(' ').toSet()).isNotEmpty()

        /** One title names a singer the other side has nowhere. */
        val hasOtherGuests = (found.title.guests - wanted.title.guests - wanted.artists).isNotEmpty() ||
            (wanted.title.guests - found.title.guests - found.artists).isNotEmpty()

        val lengthOff: Long? =
            if (wanted.recording.durationMs > 0 && recording.durationMs > 0) abs(recording.durationMs - wanted.recording.durationMs) else null
        val lengthFits = lengthOff != null && lengthOff <= if (sameMaster) SAME_LENGTH_MS else SAME_LENGTH_REMASTER_MS
        val tooShort = recording.durationMs > 0 && recording.durationMs < wanted.recording.atLeastMs - SAME_LENGTH_MS
    }

    /** How many of the words two names share, 0 to 1. */
    private fun likeness(a: String, b: String): Double {
        val left = a.split(' ').toSet()
        val right = b.split(' ').toSet()
        return left.intersect(right).size.toDouble() / left.union(right).size
    }
}
