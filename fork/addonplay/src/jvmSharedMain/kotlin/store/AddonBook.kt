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
package org.simpmusic.fork.addonplay.store

import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.AddonPause
import com.maxrave.domain.fork.addons.AddonQuality
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.domain.fork.addons.AddonSettings
import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.limits.LimitChoice
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.addons.protocol.Manifest
import java.io.IOException
import java.util.UUID

/** The user's addons: what Settings changes and what the player asks. */
internal class AddonBook(
    private val file: AddonFile,
    private val limits: LimitFile,
    private val resolver: AddonResolver,
    scope: CoroutineScope,
) : AddonSettings {
    /** One addon ready to be asked. */
    class Active(val addon: Addon, val name: String, val downloads: Boolean)

    private val lock = Mutex()
    private var saved: SavedAddons? = null
    private var shown: List<SavedAddon>? = null
    private val rows = MutableStateFlow<List<AddonRow>>(emptyList())
    override val addons: StateFlow<List<AddonRow>> = rows.asStateFlow()

    /** The addons that are on, best first. Empty until the file is read, and always when the user has none. */
    private val _active = MutableStateFlow<List<Active>>(emptyList())
    val active: StateFlow<List<Active>> = _active.asStateFlow()

    private val _atmos = MutableStateFlow(false)
    override val atmos: StateFlow<Boolean> = _atmos.asStateFlow()

    init {
        scope.launch { tried { change { it } } }
    }

    override suspend fun add(pasted: String): String? {
        if (pasted.isBlank()) return "paste the addon's address first"
        return told {
            val found = resolver.discover(pasted)
            var twice = false
            change { old ->
                twice = old.addons.any { file.unlock(it.secret) == found.address }
                if (twice) old else old.copy(addons = old.addons + savedOf(UUID.randomUUID().toString(), found.address, found.manifest))
            }
            if (twice) "this addon is already in the list" else null
        }
    }

    override suspend fun setOrder(ids: List<String>) = tried {
        change { old -> old.copy(addons = old.addons.sortedBy { ids.indexOf(it.id).takeIf { place -> place >= 0 } ?: Int.MAX_VALUE }) }
    }

    override suspend fun setEnabled(id: String, on: Boolean) = tried { changeOne(id) { it.copy(enabled = on) } }

    override suspend fun setQuality(id: String, quality: String?) = tried { changeOne(id) { it.copy(quality = quality) } }

    override suspend fun setAgent(id: String, agent: AddonAgent) = tried { changeOne(id) { it.copy(agent = agent) } }

    override suspend fun setLimits(id: String, limits: AddonLimits) = tried { changeOne(id) { it.copy(limits = limits) } }

    override suspend fun remove(id: String) = tried {
        change { old -> old.copy(addons = old.addons.filterNot { it.id == id }, choices = old.choices.filterValues { it != id }) }
        limits.forget(id)
    }

    override suspend fun refresh(id: String): String? = told {
        val one = lock.withLock { load() }.addons.find { it.id == id } ?: return@told null
        val addon = addonOf(one) ?: return@told NOT_READABLE
        val manifest = resolver.manifest(addon)
        changeOne(id) { old ->
            val fresh = savedOf(id, addon.base, manifest)
            old.copy(
                name = fresh.name,
                qualities = fresh.qualities,
                downloads = fresh.downloads,
                quality = old.quality?.takeIf { q -> fresh.qualities.any { it.value == q } },
            )
        }
        null
    }

    override fun pause(id: String): AddonPause? = known(id)?.let { resolver.setAside(it) }?.let { AddonPause(it.why, it.untilMs) }

    override fun retry(id: String) {
        known(id)?.let { resolver.retry(it) }
    }

    override fun playsAtmos(): Boolean = resolver.playsAtmos()

    override suspend fun setAtmos(on: Boolean) = tried { change { it.copy(atmos = on) } }

    /** [YOUTUBE], an addon's id, or null when the user left it to the app. */
    suspend fun choice(videoId: String): String? = try {
        lock.withLock { load() }.choices[videoId]
    } catch (_: IOException) {
        null // the file can't be read now, and then no addon is on either
    }

    suspend fun setChoice(videoId: String, choice: String?) = tried {
        change { old ->
            val others = old.choices - videoId
            val all = if (choice == null) others else others + (videoId to choice)
            old.copy(choices = all.entries.drop((all.size - CHOICES_KEPT).coerceAtLeast(0)).associate { it.key to it.value })
        }
    }

    private fun known(id: String): Addon? = _active.value.find { it.addon.id == id }?.addon

    private suspend fun changeOne(id: String, change: (SavedAddon) -> SavedAddon) =
        change { old -> old.copy(addons = old.addons.map { if (it.id == id) change(it) else it }) }

    private suspend fun change(change: (SavedAddons) -> SavedAddons) = lock.withLock {
        val old = load()
        val new = change(old)
        if (new != old) {
            withContext(Dispatchers.IO) { file.write(new) }
            saved = new
        }
        show(new)
    }

    private suspend fun load(): SavedAddons = saved ?: withContext(Dispatchers.IO) { file.read() }.also { saved = it }

    private fun show(content: SavedAddons) {
        _atmos.value = content.atmos
        if (content.addons == shown) return
        shown = content.addons
        val addons = content.addons.map { it to addonOf(it) }
        rows.value = addons.map { (one, addon) -> rowOf(one, usable = addon != null) }
        _active.value = addons.mapNotNull { (one, addon) -> addon?.takeIf { one.enabled }?.let { Active(it, one.name, one.downloads) } }
    }

    private fun addonOf(one: SavedAddon): Addon? {
        val address = file.unlock(one.secret) ?: return null
        val agent = if (one.agent == AddonAgent.EDGE) UserAgents.EDGE else UserAgents.FIREFOX
        return Addon(one.id, address, one.quality, agent, LimitChoice.valueOf(one.limits.name))
    }

    private fun savedOf(id: String, address: String, manifest: Manifest) = SavedAddon(
        id = id,
        name = manifest.name,
        host = Addon(id, address).host,
        secret = file.lock(address),
        qualities = manifest.qualityOptions.map { SavedQuality(it.value, it.label) },
        downloads = manifest.allowDownloads,
    )

    private fun rowOf(one: SavedAddon, usable: Boolean) = AddonRow(
        id = one.id,
        name = one.name,
        host = one.host,
        enabled = one.enabled,
        quality = one.quality,
        qualities = one.qualities.map { AddonQuality(it.value, it.label) },
        agent = one.agent,
        limits = one.limits,
        usable = usable,
    )

    /** With a full disk, or a file another program holds, everything stays as it was, and the screen shows that. */
    private suspend fun tried(action: suspend () -> Unit) {
        try {
            action()
        } catch (e: IOException) {
            Logger.w("Addons", "the addons' file couldn't be read or written: ${e.javaClass.simpleName}")
        }
    }

    /** An addon's failure or a full disk, as words. Neither message can hold an address. */
    private suspend fun told(action: suspend () -> String?): String? = try {
        action()
    } catch (e: AddonFailure) {
        e.message ?: "the addon can't be used"
    } catch (_: IOException) {
        "couldn't save the addon"
    }

    companion object {
        const val YOUTUBE = "youtube"
        private const val NOT_READABLE = "its address can't be read any more, so add it again"
        private const val CHOICES_KEPT = 2000
    }
}
