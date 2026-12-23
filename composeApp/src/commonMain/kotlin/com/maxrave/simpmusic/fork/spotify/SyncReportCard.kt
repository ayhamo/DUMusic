/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import org.jetbrains.compose.resources.stringResource
import org.simpmusic.fork.spotifyapp.ListOutcome
import org.simpmusic.fork.spotifyapp.SyncReport
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.liked_songs
import simpmusic.composeapp.generated.resources.playlists
import simpmusic.composeapp.generated.resources.spotify_sync_ended
import simpmusic.composeapp.generated.resources.spotify_sync_held
import simpmusic.composeapp.generated.resources.spotify_sync_held_allow
import simpmusic.composeapp.generated.resources.spotify_sync_held_confirm
import simpmusic.composeapp.generated.resources.spotify_sync_held_title
import simpmusic.composeapp.generated.resources.spotify_sync_last
import simpmusic.composeapp.generated.resources.spotify_sync_other_spotify
import simpmusic.composeapp.generated.resources.spotify_sync_other_youtube
import simpmusic.composeapp.generated.resources.spotify_sync_paused
import simpmusic.composeapp.generated.resources.spotify_sync_problem_failed
import simpmusic.composeapp.generated.resources.spotify_sync_report_added
import simpmusic.composeapp.generated.resources.spotify_sync_report_missing
import simpmusic.composeapp.generated.resources.spotify_sync_report_removed
import simpmusic.composeapp.generated.resources.spotify_sync_report_same
import simpmusic.composeapp.generated.resources.spotify_sync_report_unfinished
import simpmusic.composeapp.generated.resources.spotify_sync_start_over
import simpmusic.composeapp.generated.resources.spotify_sync_start_over_info
import simpmusic.composeapp.generated.resources.spotify_sync_untouched_deleted
import simpmusic.composeapp.generated.resources.spotify_sync_untouched_empty
import simpmusic.composeapp.generated.resources.spotify_sync_untouched_failed
import simpmusic.composeapp.generated.resources.spotify_sync_untouched_partial
import simpmusic.composeapp.generated.resources.spotify_sync_youtube_signed_out

/** What the last sync did to each list, and what waits for the user. */
@Composable
internal fun SyncReportCard(
    report: SyncReport,
    enabled: Boolean,
    viewModel: SpotifySyncViewModel,
) {
    var held by remember { mutableStateOf<ListOutcome?>(null) }
    val title = stringResource(Res.string.spotify_sync_last, shortTime(report.atMs))

    SettingGroup(title = title, modifier = Modifier.padding(horizontal = 16.dp)) {
        report.problem?.let { problem ->
            SettingItem(title = problemText(problem, report.pausedUntilMs), subtitle = "")
            if (problem == SyncReport.Problem.OtherSpotifyAccount || problem == SyncReport.Problem.OtherYouTubeAccount) {
                SettingItem(
                    title = stringResource(Res.string.spotify_sync_start_over),
                    subtitle = stringResource(Res.string.spotify_sync_start_over_info),
                    isEnable = enabled,
                    onClick = viewModel::startOver,
                )
            }
        }
        report.lists.forEach { list ->
            SettingItem(title = list.title(), subtitle = list.summary())
            if (list.heldRemovals > 0) {
                SettingItem(
                    title = stringResource(Res.string.spotify_sync_held_title, list.heldRemovals),
                    subtitle = stringResource(Res.string.spotify_sync_held),
                    isEnable = enabled,
                    onClick = { held = list },
                )
            }
        }
    }

    held?.let { list ->
        ConfirmDialog(
            title = list.title(),
            text = stringResource(Res.string.spotify_sync_held_confirm, list.heldRemovals),
            confirm = stringResource(Res.string.spotify_sync_held_allow),
            onConfirm = { viewModel.allowRemovals(list.id) },
            onDismiss = { held = null },
        )
    }
}

@Composable
private fun ListOutcome.title(): String = name ?: stringResource(if (isLikes) Res.string.liked_songs else Res.string.playlists)

@Composable
private fun ListOutcome.summary(): String {
    untouched?.let { return untouchedText(it) }
    return listOfNotNull(
        if (addedToSpotify + addedToYouTube > 0) stringResource(Res.string.spotify_sync_report_added, addedToSpotify, addedToYouTube) else null,
        if (removedFromSpotify + removedFromYouTube > 0) {
            stringResource(Res.string.spotify_sync_report_removed, removedFromSpotify, removedFromYouTube)
        } else {
            null
        },
        if (notOnSpotify + notOnYouTube > 0) stringResource(Res.string.spotify_sync_report_missing, notOnSpotify, notOnYouTube) else null,
        if (unfinished) stringResource(Res.string.spotify_sync_report_unfinished) else null,
    ).ifEmpty { listOf(stringResource(Res.string.spotify_sync_report_same)) }.joinToString("\n")
}

@Composable
private fun untouchedText(reason: ListOutcome.Reason): String =
    stringResource(
        when (reason) {
            ListOutcome.Reason.PartialListing -> Res.string.spotify_sync_untouched_partial
            ListOutcome.Reason.SuspiciouslyEmpty -> Res.string.spotify_sync_untouched_empty
            ListOutcome.Reason.DeletedByUser -> Res.string.spotify_sync_untouched_deleted
            ListOutcome.Reason.Failed -> Res.string.spotify_sync_untouched_failed
        },
    )

@Composable
private fun problemText(
    problem: SyncReport.Problem,
    pausedUntilMs: Long,
): String =
    when (problem) {
        SyncReport.Problem.NotConnected -> stringResource(Res.string.spotify_sync_ended)
        SyncReport.Problem.NotSignedInToYouTube -> stringResource(Res.string.spotify_sync_youtube_signed_out)
        SyncReport.Problem.OtherSpotifyAccount -> stringResource(Res.string.spotify_sync_other_spotify)
        SyncReport.Problem.OtherYouTubeAccount -> stringResource(Res.string.spotify_sync_other_youtube)
        SyncReport.Problem.Paused -> stringResource(Res.string.spotify_sync_paused, shortTime(pausedUntilMs))
        SyncReport.Problem.Failed -> stringResource(Res.string.spotify_sync_problem_failed)
    }
