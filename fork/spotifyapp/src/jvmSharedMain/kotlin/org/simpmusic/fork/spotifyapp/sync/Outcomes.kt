/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.sync

import org.simpmusic.fork.spotify.sync.ListReport
import org.simpmusic.fork.spotify.sync.Side
import org.simpmusic.fork.spotify.sync.SyncProblem
import org.simpmusic.fork.spotify.sync.SyncRun
import org.simpmusic.fork.spotify.sync.SyncStore
import org.simpmusic.fork.spotify.sync.Untouched
import org.simpmusic.fork.spotifyapp.ListOutcome
import org.simpmusic.fork.spotifyapp.SyncReport
import org.simpmusic.fork.spotifyapp.SyncReport.Problem

/** The run as it is kept and shown. Null when the sync was off, which is no news. */
internal fun SyncRun.report(atMs: Long): SyncReport? = when (val problem = problem) {
    SyncProblem.Off -> null
    is SyncProblem.Paused -> SyncReport(atMs, lists.map { it.outcome() }, Problem.Paused, problem.untilMs)
    else -> SyncReport(
        atMs,
        lists.map { it.outcome() },
        when (problem) {
            null -> null
            SyncProblem.NotConnected -> Problem.NotConnected
            SyncProblem.NotSignedInToYouTube -> Problem.NotSignedInToYouTube
            is SyncProblem.OtherAccount -> if (problem.side == Side.Spotify) Problem.OtherSpotifyAccount else Problem.OtherYouTubeAccount
            else -> Problem.Failed
        },
    )
}

private fun ListReport.outcome() = ListOutcome(
    id = list,
    name = name,
    isLikes = list == SyncStore.LIKED_SONGS,
    addedToSpotify = addedToSpotify,
    addedToYouTube = addedToYouTube,
    removedFromSpotify = removedFromSpotify,
    removedFromYouTube = removedFromYouTube,
    heldRemovals = heldRemovals,
    held = held,
    notOnYouTube = notOnYouTube,
    notOnSpotify = notOnSpotify,
    unfinished = unfinished,
    untouched = when (untouched) {
        null -> null
        Untouched.PartialListing -> ListOutcome.Reason.PartialListing
        Untouched.SuspiciouslyEmpty -> ListOutcome.Reason.SuspiciouslyEmpty
        Untouched.DeletedByUser -> ListOutcome.Reason.DeletedByUser
        Untouched.Failed -> ListOutcome.Reason.Failed
    },
)
