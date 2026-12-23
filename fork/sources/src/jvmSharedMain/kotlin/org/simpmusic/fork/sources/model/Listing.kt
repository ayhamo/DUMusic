/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.model

/** Which part of a list to get. */
data class Page(val offset: Int = 0, val limit: Int = 50) {
    init {
        require(offset >= 0 && limit > 0) { "Not a page" }
    }
}

/** One part of a list, which can be longer than asked for. [next] is what to ask for to go on, null at the end; [total] only when the source says so. */
data class Listing<T>(val items: List<T>, val next: Page?, val total: Int? = null) {
    fun <R> map(change: (T) -> R): Listing<R> = Listing(items.map(change), next, total)

    companion object {
        /** [items] as a server gave them for [page]. Without a [total], a full page means there may be more. */
        fun <T> of(items: List<T>, page: Page, total: Int? = null): Listing<T> {
            val end = page.offset + items.size
            val more = items.isNotEmpty() && if (total != null) end < total else items.size >= page.limit
            return Listing(items, page.copy(offset = end).takeIf { more }, total)
        }

        /** The part of a complete list that [page] asks for. */
        fun <T> cut(all: List<T>, page: Page): Listing<T> =
            of(all.drop(page.offset).take(page.limit), page, all.size)

        /** For a server that has no pages and gives [all] at once: asking again for the rest would only load it twice. */
        fun <T> whole(all: List<T>, page: Page): Listing<T> = Listing(all.drop(page.offset), next = null, all.size)
    }
}

/** Every page of a list that has to be known whole. */
internal suspend fun <T> everything(load: suspend (Page) -> Listing<T>): List<T> {
    val all = mutableListOf<T>()
    var page: Page? = Page(limit = 500)
    while (page != null) load(page).let { all += it.items; page = it.next }
    return all
}

/** [Unsorted] is however the source has them. */
enum class SongOrder { Name, Newest, MostPlayed, RecentlyPlayed, Random, Unsorted }

enum class AlbumOrder { Name, Artist, Newest, MostPlayed, RecentlyPlayed, Random }
