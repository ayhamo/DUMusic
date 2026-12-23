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
package com.maxrave.fork.canvas

/** A small map kept as text in one setting, a line per entry. Past [limit] the oldest entry goes. */
class SavedLines(
    private val limit: Int,
) {
    private val entries = LinkedHashMap<String, String>()

    val size: Int get() = entries.size

    operator fun get(key: String): String? = entries[clean(key)]

    /** Null removes the entry. */
    operator fun set(
        key: String,
        value: String?,
    ) {
        val name = clean(key)
        entries.remove(name)
        if (value != null) entries[name] = clean(value)
        while (entries.size > limit) entries.remove(entries.keys.first())
    }

    fun load(text: String?) {
        entries.clear()
        text.orEmpty().lineSequence().forEach { line ->
            val tab = line.indexOf('\t')
            if (tab > 0) set(line.substring(0, tab), line.substring(tab + 1))
        }
    }

    fun text(): String = entries.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}

/** Songs a source had nothing for. They are asked again after a day; a failed request must never be put here. */
class Misses(
    limit: Int = 500,
) {
    private val saved = SavedLines(limit)

    fun load(text: String?) = saved.load(text)

    fun text(): String = saved.text()

    fun add(
        key: String,
        nowMs: Long,
    ) {
        saved[key] = nowMs.toString()
    }

    fun forget(key: String) {
        saved[key] = null
    }

    fun has(
        key: String,
        nowMs: Long,
    ): Boolean = saved[key]?.toLongOrNull()?.let { nowMs - it in 0 until KEEP_MS } == true

    companion object {
        const val KEEP_MS = 24L * 60 * 60 * 1000
    }
}
