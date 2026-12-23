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
package com.maxrave.simpmusic.fork.addons

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.PlayingQuality
import com.maxrave.domain.fork.addons.QualityBadge
import com.maxrave.simpmusic.ui.screen.player.content.toAudioQualityLabel
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons_looking
import simpmusic.composeapp.generated.resources.quality_atmos
import simpmusic.composeapp.generated.resources.quality_hi_res
import simpmusic.composeapp.generated.resources.quality_high
import simpmusic.composeapp.generated.resources.quality_lossless

private val nothing = MutableStateFlow<PlayingQuality?>(null)

/** YouTube's two 256 kbps formats, for Premium accounts. */
private val HIGH_ITAGS = setOf(141, 774)

/** What is heard, or null while the user has no addon that is on. */
@Composable
internal fun playingQuality(): PlayingQuality? {
    val koin = getKoin()
    val flow = remember(koin) { koin.getOrNull<AddonPlayback>()?.quality ?: nothing }
    val quality by flow.collectAsStateWithLifecycle()
    return quality
}

/** "Lossless", "Upgrading quality", or null when there is nothing to praise or no addon. */
@Composable
internal fun addonBadge(format: NewFormatEntity?): String? {
    val now = playingQuality() ?: return null
    val badge = now.badge ?: QualityBadge.HIGH.takeIf { now.addonId == null && format?.videoId == now.videoId && format.itag in HIGH_ITAGS }
    return when {
        now.looking -> stringResource(Res.string.addons_looking)
        badge == null -> null
        else -> stringResource(badge.text())
    }
}

/** The players' quality line: YouTube's figures as ever, or the badge and figures of the copy that plays. */
@Composable
internal fun qualityLine(format: NewFormatEntity?): String? {
    val badge = addonBadge(format)
    val figures = playingQuality()?.takeIf { it.addonId != null }?.details ?: format.toAudioQualityLabel()
    return listOfNotNull(badge, figures).joinToString(" · ").ifEmpty { null }
}

/** The badge for the player styles without a quality line. Takes no room without one. */
@Composable
internal fun AddonBadgeLine(
    badge: String?,
    color: Color,
) {
    if (badge != null) Text(text = badge, style = typo().bodySmall, color = color, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

private fun QualityBadge.text() =
    when (this) {
        QualityBadge.ATMOS -> Res.string.quality_atmos
        QualityBadge.HI_RES -> Res.string.quality_hi_res
        QualityBadge.LOSSLESS -> Res.string.quality_lossless
        QualityBadge.HIGH -> Res.string.quality_high
    }
