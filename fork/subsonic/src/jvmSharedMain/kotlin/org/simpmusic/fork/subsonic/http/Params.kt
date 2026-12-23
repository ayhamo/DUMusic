package org.simpmusic.fork.subsonic.http

internal typealias Param = Pair<String, String>

/** Request parameters: null leaves one out, a list repeats it once per item. */
internal fun params(vararg values: Pair<String, Any?>): List<Param> = values.flatMap { (name, value) ->
    when (value) {
        null -> emptyList()
        is Iterable<*> -> value.map { name to it.toString() }
        else -> listOf(name to value.toString())
    }
}
