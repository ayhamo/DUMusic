/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** SimpMusic's settings in memory: what Spotify's sign-in and the fork's own keys need. Anything else fails the test. */
class TestSettings {
    val values = MutableStateFlow(emptyMap<String, Any>())

    operator fun get(name: String): Any? = values.value[name]

    operator fun set(name: String, value: Any) {
        values.value += name to value
    }

    val manager: DataStoreManager = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DataStoreManager::class.java)) { _, method, args ->
        try {
            answer(method.name, args.orEmpty())
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    } as DataStoreManager

    private fun answer(method: String, args: Array<out Any?>): Any? = when {
        method == "getString" -> values.map { it[args[0]] as String? }
        method == "putString" -> Unit.also { set(args[0] as String, args[1]!!) }
        method == "getSpdc" || method.startsWith("getSpotify") -> flowOf(method.removePrefix("get"))
        method.startsWith("setSpotify") -> Unit.also { set(method.removePrefix("set"), args[0]!!) }
        method == "toString" -> "TestSettings"
        else -> error("$method isn't expected")
    }

    private fun flowOf(name: String): Flow<Any> = values.map { it[name] ?: if (name.endsWith("Expires")) 0L else "" }
}
