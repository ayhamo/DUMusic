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
package org.simpmusic.fork.addonplay

import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonSettings
import com.maxrave.ktorext.network.applyAppNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.simpmusic.fork.addonplay.play.AddonFollower
import org.simpmusic.fork.addonplay.play.AddonPlayer
import org.simpmusic.fork.addonplay.play.CopyFinder
import org.simpmusic.fork.addonplay.play.PlayingChoice
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addonplay.play.SoundReader
import org.simpmusic.fork.addonplay.save.SongSaver
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addonplay.store.AddonFile
import org.simpmusic.fork.addonplay.store.LimitFile
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.addons.net.copyClient
import org.simpmusic.fork.sources.account.SecretCipher
import java.io.File

/**
 * Everything about addons that lives as long as the app. Making one reads a small file and asks nobody anything.
 *
 * @param folder the app's own folder, on the phone one that Android never backs up.
 * @param isMetered whether the network in use costs the user by its size.
 */
class AddonSystem(folder: File, cipher: SecretCipher, decoders: Decoders, isMetered: () -> Boolean = { false }) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Follows the app's proxy and DNS settings, and carries none of its sign-ins. */
    private val plain = OkHttpClient.Builder().applyAppNetwork().build()
    private val limits = LimitFile(File(folder, "addon-limits.json"), scope)
    private val resolver = AddonResolver(plain, scope, limits, decoders)
    private val book = AddonBook(AddonFile(File(folder, "addons.json"), cipher), limits, resolver, scope)

    val settings: AddonSettings get() = book

    /** Opens the copies themselves, under the same rules about where a link may lead. */
    val http: OkHttpClient by lazy { copyClient(plain) }

    @Volatile
    private var follower: AddonFollower? = null

    /** Says nothing until a player is there. */
    val playback: AddonPlayback get() = playing
    private val playing = PlayingChoice(book, scope)

    @Volatile
    private var finder: CopyFinder? = null
    val downloads: AddonDownloads = SongSaver(book, { finder }, { http }, plain, File(folder, "addon-saving"), isMetered, scope)

    /** From here on [player] is given copies, which [reader] compares with YouTube's sound first. */
    fun attach(player: AddonPlayer, reader: SoundReader): Job {
        val finder = CopyFinder(resolver, reader, System::currentTimeMillis).also { this.finder = it }
        val follower = AddonFollower(book, resolver, finder, player, scope, System::currentTimeMillis)
        this.follower = follower
        playing.follow(follower, player)
        return follower.start()
    }

    /** The copy [videoId] may start with right now. Cheap: called for every song that is loaded. */
    fun readyFor(videoId: String): ReadyCopy? = follower?.readyFor(videoId)

    fun failed(copy: ReadyCopy, notDecoded: Boolean) {
        follower?.failed(copy, notDecoded)
    }

    suspend fun renew(copy: ReadyCopy): Boolean = follower?.renew(copy) ?: false

    /** Songs from the user's own sources have ids like `own:song:...`; no YouTube id has a colon. */
    fun isOwnFile(videoId: String) = ':' in videoId
}
