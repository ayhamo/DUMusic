/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The transition editor's overrides, one per pair of songs (spec/automix/editor.md §1,
 * override.schema.json), shared by the phone and the PC: the players hand them to the planner
 * ([ForkV2Automix.planPlayed]) and the Transitions screen writes them.
 *
 * - **Key:** "fromId>toId" ([pairKey]), the extension's and the phone patches' key.
 * - **Stored as** one JSON object for the whole map, `{"a>b": override, …}`, each value as
 *   [ForkV2MixOverride.toJson] writes it. Where that string lives is handed in ([install]).
 * - **No cap** (editor.md §1, ruled 2026-12-11 [all]): every
 *   override is kept, locked or not. Until then 500 unlocked, the oldest `savedAt` going first, and 500
 *   locked, a lock past that refused ("500 pairs are locked already: unlock one first"); the mix file's
 *   cap went with it, so a file of any size is kept whole. A lock is the user saying "keep this one".
 * - **Auto is the reset:** an override that normalizes to nothing but Auto is deleted, so a lock
 *   alone keeps nothing.
 *
 * The map is held in a [MutableStateFlow] and changed with compare-and-set ([update]), because this
 * lives in commonMain with no lock primitive: the planner reads it on the playback thread each tick
 * while the editor writes from the UI thread.
 */
object ForkV2OverrideStore {

    /** editor.md pair key */
    fun pairKey(fromId: String, toId: String): String = "$fromId>$toId"

    /**
     * The two ids of a pair key, either this store's "a>b" or "a->b".
     * Split on the first separator: YouTube ids carry '-' but never '>'.
     */
    fun idsOf(key: String): Pair<String, String>? {
        val legacy = key.indexOf("->")
        if (legacy > 0) return key.substring(0, legacy) to key.substring(legacy + 2)
        val i = key.indexOf('>')
        return if (i > 0) key.substring(0, i) to key.substring(i + 1) else null
    }

    /**
     * The refusal for a lock on a pair with no edit: a lock alone normalizes to Auto and would be
     * dropped (editor.md §1), so it is said rather than lost; the extension disables its Lock button
     * there instead.
     */
    const val NOTHING_TO_LOCK = "Nothing to lock: these two songs mix on Auto"

    /** What is said to a change while the saved mixes can't be read: they would be lost under it. */
    const val CANNOT_READ = "Your saved mixes can't be read, so nothing is saved over them"

    /** What is wrong with the place the map is kept in. */
    enum class Trouble {
        /** It holds something that can't be read. Nothing is changed or written until it can. */
        UNREADABLE,

        /** The last write failed: the change plays, and is gone when the app closes unless a later write works. */
        NOT_WRITTEN,
    }

    @Volatile
    private var _trouble: Trouble? = null
    val trouble: Trouble? get() = _trouble

    /** The Automix version an override is saved under: the fork has only Automix v2 (the extension's 3). */
    const val ENGINE = 3

    private val map = MutableStateFlow<Map<String, ForkV2MixOverride>>(emptyMap())

    /** Every override by pair key, oldest saved first (read-only copies are made by [get]). */
    val overrides: StateFlow<Map<String, ForkV2MixOverride>> = map.asStateFlow()

    private val _changes = MutableStateFlow(0)

    /** bumps on every write, for UIs and the planner memo */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private var load: (() -> String?)? = null
    private var save: ((String) -> Unit)? = null

    /** ms since the epoch for `savedAt`; tests set it. */
    var clock: () -> Long = { nowMs() }

    fun get(fromId: String, toId: String): ForkV2MixOverride? = map.value[pairKey(fromId, toId)]?.copy()

    /**
     * saves (normalized, savedAt = now, v, engine); returns null when saved, else the refusal sentence
     * shown to the user. Only [CANNOT_READ] is refused since the caps went (2026-12-11).
     *
     * [override] is the pair's whole edit, lock included: an editor changing one field starts from
     * [get]'s copy. An override that normalizes to Auto removes the pair ([reset]).
     */
    fun put(fromId: String, toId: String, override: ForkV2MixOverride): String? =
        write(pairKey(fromId, toId), ForkV2MixOverride.normalize(override))

    /** One pair for [putAll]: the pair's whole edit, as [put] takes it. */
    class Put(val fromId: String, val toId: String, val override: ForkV2MixOverride)

    /**
     * [put] for many pairs at once (a mix file's import): each pair is written as [put] writes it, in
     * order, with its own `savedAt` from [clock], so the map comes out as [put] in a loop leaves it.
     * Returns, per item, null when saved or [put]'s refusal sentence.
     *
     * Why: an import of a 388-mix file called [put] per mix, and each [put] encodes and saves the whole
     * map and tells [changes]: quadratic work on
     * the UI thread, a freeze on the PC and an ANR risk on the phone (audit 2026-11-28 area 3 #3). Here
     * the map changes once, is saved once and [changes] bumps once.
     */
    fun putAll(items: List<Put>): List<String?> {
        if (items.isEmpty()) return emptyList()
        if (!canSave()) return items.map { CANNOT_READ }
        val writes = items.map { Triple(pairKey(it.fromId, it.toId), ForkV2MixOverride.normalize(it.override), clock()) }
        var refusals: List<String?> = emptyList()
        map.update { old ->
            val next = LinkedHashMap(old)
            refusals = writes.map { (key, ov, now) -> step(next, key, ov, now) }
            next
        }
        if (refusals.any { it == null }) {
            persist()
            bump()
        }
        return refusals
    }

    /** drops the pair's override (Reset to Auto) */
    fun reset(fromId: String, toId: String) {
        write(pairKey(fromId, toId), null)
    }

    /** returns null when done, else the refusal sentence */
    fun setLocked(fromId: String, toId: String, locked: Boolean): String? {
        val o = get(fromId, toId) ?: return if (locked) NOTHING_TO_LOCK else null
        if (o.lock == locked) return null
        o.lock = locked
        return put(fromId, toId, o)
    }

    /**
     * platform persistence: one JSON string for the whole map; installed by each app at start
     *
     * Reads the map at once (a value it can't read is skipped, the rest kept) and saves on every
     * write after. Calling it again re-reads, which is what a restored backup needs.
     */
    fun install(load: () -> String?, save: (String) -> Unit) {
        this.load = load
        this.save = save
        read()
    }

    /** False while what is saved can't be read. That may pass (a locked file), so it is tried again. */
    fun canSave(): Boolean {
        if (_trouble == Trouble.UNREADABLE) read()
        return _trouble != Trouble.UNREADABLE
    }

    /** Writes again what the last write couldn't. False when it still can't be, or there is nothing to write over. */
    fun saveAgain(): Boolean {
        if (_trouble == Trouble.NOT_WRITTEN) {
            persist()
            bump()
        }
        return _trouble == null
    }

    private fun read() {
        val text = runCatching { load?.invoke() }
        val readable = text.isSuccess && (text.getOrNull().isNullOrBlank() || parse(text.getOrNull()) != null)
        map.value = decode(text.getOrNull())
        _trouble = if (readable) null else Trouble.UNREADABLE
        bump()
    }

    /** Back to an empty, uninstalled store (tests). */
    internal fun clear() {
        load = null
        save = null
        _trouble = null
        map.value = emptyMap()
        clock = { nowMs() }
        bump()
    }

    // ---------------------------------------------------------------------------------------------

    private fun write(key: String, ov: ForkV2MixOverride?): String? {
        if (!canSave()) return CANNOT_READ
        var refusal: String? = null
        val now = clock()
        map.update { old ->
            val next = LinkedHashMap(old)
            refusal = step(next, key, ov, now)
            if (refusal != null) old else next
        }
        if (refusal != null) return refusal
        persist()
        bump()
        return null
    }

    /**
     * One write into [next] ([put], [reset], each item of [putAll]): the pair moved to the end with
     * `engine` and `savedAt` stamped, and null (no refusal: every override is kept, editor.md §1).
     */
    private fun step(next: LinkedHashMap<String, ForkV2MixOverride>, key: String, ov: ForkV2MixOverride?, now: Long): String? {
        next.remove(key)
        if (ov != null) {
            ov.engine = ENGINE
            ov.savedAt = now
            next[key] = ov
        }
        return null
    }

    /**
     * Writes the map out. Without a lock two writers can save out of order, so a save is repeated
     * until the map it wrote is still the current one: the last save always holds the newest map.
     * One that fails is kept as [trouble], for the editor to say.
     */
    private fun persist() {
        val s = save ?: return
        var snap: Map<String, ForkV2MixOverride>
        do {
            snap = map.value
            _trouble = if (runCatching { s(encode(snap)) }.isSuccess) null else Trouble.NOT_WRITTEN
        } while (map.value !== snap)
    }

    private fun bump() {
        _changes.update { it + 1 }
    }

    internal fun encode(m: Map<String, ForkV2MixOverride>): String =
        ForkV2Json.write(LinkedHashMap<String, Any?>().apply { for ((k, v) in m) put(k, v.toJson()) })

    /** Null when [text] isn't a saved map at all. */
    @Suppress("UNCHECKED_CAST")
    private fun parse(text: String?): Map<String, Any?>? = text?.let { runCatching { ForkV2Json.parse(it) }.getOrNull() } as? Map<String, Any?>

    internal fun decode(text: String?): Map<String, ForkV2MixOverride> {
        val out = LinkedHashMap<String, ForkV2MixOverride>()
        if (text.isNullOrBlank()) return out
        val json = parse(text) ?: return out
        for ((k, v) in json) {
            if (idsOf(k) == null) continue
            val ov = runCatching { ForkV2MixOverride.fromJson(v) }.getOrNull() ?: continue
            out[k] = ov
        }
        return out
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
}
