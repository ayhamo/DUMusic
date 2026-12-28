/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class AutomixSwitchTest {
    private val crossfade = MutableStateFlow(DataStoreManager.TRUE)
    private val duration = MutableStateFlow(DataStoreManager.CROSSFADE_DURATION_AUTO)
    private val automix = MutableStateFlow(true)
    private val texts = mutableMapOf<String, String>()

    private val settings =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DataStoreManager::class.java)) { _, method, args ->
            when (method.name) {
                "getCrossfadeEnabled" -> crossfade
                "getCrossfadeDuration" -> duration
                "getAutomixV2" -> automix
                "getString" -> MutableStateFlow(texts[args[0]])
                "putString" -> texts[args[0] as String] = args[1] as String
                "setCrossfadeEnabled" -> crossfade.value = if (args[0] as Boolean) DataStoreManager.TRUE else DataStoreManager.FALSE
                "setCrossfadeDuration" -> duration.value = args[0] as Int
                "setAutomixV2" -> automix.value = args[0] as Boolean
                else -> error("unexpected ${method.name}")
            }.let { if (args?.lastOrNull() is Continuation<*>) Unit else it }
        } as DataStoreManager

    private fun isOn() = runBlocking { settings.automixOn.first() }

    private fun switch(on: Boolean) = runBlocking { settings.setAutomixOn(on) }

    @Test
    fun itIsOnlyOnWhileItCanMix() {
        assertEquals(true, isOn())
        crossfade.value = DataStoreManager.FALSE
        assertEquals(false, isOn())
        crossfade.value = DataStoreManager.TRUE
        duration.value = 5000
        assertEquals(false, isOn())
    }

    @Test
    fun offBringsBackTheCrossfadeFromBefore() {
        duration.value = 5000
        switch(true)
        assertEquals(true, isOn())
        switch(false)
        assertEquals(5000, duration.value)
        assertEquals(DataStoreManager.TRUE, crossfade.value)
    }

    @Test
    fun offAlsoStopsTheCrossfadeOfANewInstall() {
        switch(false)
        assertEquals(DataStoreManager.FALSE, crossfade.value)
        assertEquals(false, isOn())
    }

    @Test
    fun autoChosenByHandGoesBackToTheLengthBeforeIt() {
        crossfade.value = DataStoreManager.FALSE
        switch(true)
        runBlocking { settings.rememberCrossfade() }
        duration.value = 12_000
        runBlocking { settings.rememberCrossfade() }
        duration.value = DataStoreManager.CROSSFADE_DURATION_AUTO
        assertEquals(true, isOn())
        switch(false)
        assertEquals(12_000, duration.value)
        assertEquals(DataStoreManager.TRUE, crossfade.value)
    }

    @Test
    fun offBringsBackNoCrossfade() {
        crossfade.value = DataStoreManager.FALSE
        duration.value = 8000
        switch(true)
        assertEquals(true, isOn())
        switch(false)
        assertEquals(DataStoreManager.FALSE, crossfade.value)
        assertEquals(8000, duration.value)
        assertEquals(false, automix.value)
    }
}
