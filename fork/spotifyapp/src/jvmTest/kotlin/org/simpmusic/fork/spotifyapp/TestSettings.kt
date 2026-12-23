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
