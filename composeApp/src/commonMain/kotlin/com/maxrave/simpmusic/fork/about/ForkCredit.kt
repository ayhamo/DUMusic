/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.expect.openUrl
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.fork_added
import simpmusic.composeapp.generated.resources.fork_added_analysis
import simpmusic.composeapp.generated.resources.fork_added_automix
import simpmusic.composeapp.generated.resources.fork_added_coil
import simpmusic.composeapp.generated.resources.fork_added_metrolist
import simpmusic.composeapp.generated.resources.fork_added_prism
import simpmusic.composeapp.generated.resources.fork_added_sources
import simpmusic.composeapp.generated.resources.fork_added_youlyplus
import simpmusic.composeapp.generated.resources.fork_based_on
import simpmusic.composeapp.generated.resources.fork_modified

/** The credit SimpMusic's licence asks every fork to show, word for word. Don't remove it. */
@Composable
fun ForkCredit() {
    Text(
        text = stringResource(Res.string.fork_based_on),
        style = typo().titleSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.clickable { openUrl("https://github.com/maxrave-dev/SimpMusic") }.padding(horizontal = 25.dp, vertical = 12.dp),
    )
    Text(
        text = stringResource(Res.string.fork_modified),
        style = typo().bodySmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 25.dp),
    )
}

private class Work(val name: String, val licence: String, val page: String, val use: StringResource)

private val ADDED =
    listOf(
        Work("Metrolist", "GPL-3.0", "https://github.com/MetrolistGroup/Metrolist", Res.string.fork_added_metrolist),
        Work("AutoMix by heydavidf", "AGPL-3.0", "https://github.com/heydavidf/automix", Res.string.fork_added_automix),
        Work("Beat This!", "MIT", "https://github.com/CPJKU/beat_this", Res.string.fork_added_analysis),
        Work("FireRedVAD", "Apache-2.0", "https://github.com/FireRedTeam/FireRedVAD", Res.string.fork_added_analysis),
        Work("ONNX Runtime", "MIT", "https://github.com/microsoft/onnxruntime", Res.string.fork_added_analysis),
        Work("Essentia", "AGPL-3.0", "https://github.com/MTG/essentia", Res.string.fork_added_analysis),
        Work("Prism", "GPL-3.0", "https://github.com/Yigder/Prism", Res.string.fork_added_prism),
        Work("YouLyPlus", "MIT", "https://github.com/ibratabian17/YouLyPlus", Res.string.fork_added_youlyplus),
        Work("Coil", "Apache-2.0", "https://github.com/coil-kt/coil", Res.string.fork_added_coil),
        Work("smbj", "Apache-2.0", "https://github.com/hierynomus/smbj", Res.string.fork_added_sources),
        Work("mbassador", "MIT", "https://github.com/bennidi/mbassador", Res.string.fork_added_sources),
        Work("Jellyfin Kotlin SDK", "LGPL-3.0", "https://github.com/jellyfin/jellyfin-sdk-kotlin", Res.string.fork_added_sources),
    )

/** What this fork adds from others; the same list as NOTICES.md. */
@Composable
fun AddedCredits() {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(stringResource(Res.string.fork_added), style = typo().titleSmall, modifier = Modifier.padding(horizontal = 25.dp, vertical = 5.dp))
        for (work in ADDED) {
            Column(Modifier.fillMaxWidth().clickable { openUrl(work.page) }.padding(horizontal = 25.dp, vertical = 5.dp)) {
                Text("${work.name} (${work.licence})", style = typo().bodyMedium)
                Text(stringResource(work.use), style = typo().bodySmall)
            }
        }
    }
}
