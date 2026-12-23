package org.simpmusic.fork.addonplay

import com.maxrave.domain.fork.addons.AddonSettings
import com.maxrave.ktorext.network.applyAppNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addonplay.store.AddonFile
import org.simpmusic.fork.addonplay.store.LimitFile
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.sources.account.SecretCipher
import java.io.File

/**
 * Everything about addons that lives as long as the app. Making one reads a small file and asks nobody anything.
 *
 * @param folder the app's own folder, on the phone one that Android never backs up.
 */
class AddonSystem(folder: File, cipher: SecretCipher, decoders: Decoders) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Follows the app's proxy and DNS settings, and carries none of its sign-ins. */
    private val http = OkHttpClient.Builder().applyAppNetwork().build()
    private val limits = LimitFile(File(folder, "addon-limits.json"), scope)
    private val resolver = AddonResolver(http, scope, limits, decoders)
    private val book = AddonBook(AddonFile(File(folder, "addons.json"), cipher), limits, resolver, scope)

    val settings: AddonSettings get() = book
}
