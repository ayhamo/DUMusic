/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.entities.GoogleAccountEntity
import com.maxrave.domain.data.model.account.AccountInfo
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.AccountRepository
import com.maxrave.domain.repository.BrowserCookies
import com.maxrave.domain.repository.BrowserLoginRepository
import com.maxrave.domain.repository.BrowserLoginTarget
import com.maxrave.domain.repository.BrowserProfile
import com.maxrave.domain.repository.BrowserProfileStatus
import com.maxrave.domain.repository.CommonRepository
import com.maxrave.simpmusic.server.bridge.Accounts
import com.maxrave.simpmusic.server.bridge.fake
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The saved accounts and the cookie in use always belong to the same person, whenever a sign-in ends. */
class SignInGivenUpTest {
    private val settings = mutableMapOf<String, String>()
    private val cookie = MutableStateFlow("cookie of A")
    private val loggedIn = MutableStateFlow(DataStoreManager.Values.TRUE)
    private val saved = linkedMapOf("@a" to GoogleAccountEntity(email = "@a", name = "A", cache = "cookie of A", isUsed = true))
    private val writing = CompletableDeferred<Unit>()
    private val goOn = CompletableDeferred<Unit>()
    private var full = false
    private var cookieFile: String? = null

    private val dataStore =
        fake<DataStoreManager> { name, arguments ->
            when (name) {
                "getCookie" -> cookie
                "getPageId" -> flowOf("")
                "getAuthUser" -> flowOf(0)
                "getLoggedIn" -> loggedIn
                "getString" -> flowOf(settings[arguments[0] as String])
                "putString" -> { settings[arguments[0] as String] = arguments[1] as String }
                "setCookie" -> { cookie.value = arguments[0] as String }
                "setLoggedIn" -> { loggedIn.value = if (arguments[0] as Boolean) "TRUE" else "FALSE" }
                "setSyncFollowToYouTube" -> Unit
                else -> error(name)
            }
        }
    private val repository =
        fake<AccountRepository> { name, arguments ->
            when (name) {
                "getGoogleAccounts" -> flow<Any?> { emit(saved.values.toList()) }
                "getUsedGoogleAccount" -> flow<Any?> { emit(saved.values.firstOrNull { it.isUsed }) }
                "getAccountInfo" -> flowOf(listOf(AccountInfo(name = "B", email = "@b", thumbnails = emptyList())))
                "updateGoogleAccountUsed" ->
                    flow<Any?> {
                        val email = arguments[0] as String
                        saved[email] = saved.getValue(email).copy(isUsed = arguments[1] as Boolean)
                        emit(1)
                    }
                "insertGoogleAccount" ->
                    flow<Any?> {
                        writing.complete(Unit)
                        goOn.await()
                        check(!full) { "the disk is full" }
                        val account = arguments[0] as GoogleAccountEntity
                        saved[account.email] = account
                        emit(1L)
                    }
                "deleteGoogleAccount" -> { saved.remove(arguments[0] as String); Unit }
                else -> error(name)
            }
        }
    private val common =
        fake<CommonRepository> { name, arguments ->
            when (name) {
                "writeTextToFile" -> true.also { cookieFile = arguments[0] as String }
                else -> error(name)
            }
        }
    private val browsers =
        object : BrowserLoginRepository {
            override suspend fun profiles(target: BrowserLoginTarget): List<BrowserProfile> = error("Not asked for")

            override suspend fun cookies(profile: BrowserProfile, target: BrowserLoginTarget) = BrowserCookies("cookie of B", "file of B")

            override suspend fun youTubeCookiesAgain(key: String): BrowserCookies = error("Not asked for")
        }
    private val profile = BrowserProfile("1", "Firefox", "B", BrowserProfileStatus.entries.first())

    private fun signingInB(steps: suspend (Accounts) -> Unit) =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.Default)
            try {
                val accounts = Accounts(dataStore, repository, common, browsers, scope)
                val work = async(Dispatchers.Default) { accounts.importFrom(profile, BrowserLoginTarget.YOUTUBE) }
                writing.await()
                steps(accounts)
                goOn.complete(Unit)
                work.await()
                accounts.logOutAllAfter()
            } finally {
                scope.cancel()
            }
        }

    private var signOutAtEnd = false

    private suspend fun Accounts.logOutAllAfter() {
        if (signOutAtEnd) logOutAll()
    }

    private fun used() = saved.values.filter { it.isUsed }.map { it.email }

    @Test
    fun `given up while it is being saved, it is saved whole`() {
        signingInB { it.cancelSignIn() }
        assertEquals(listOf("@b"), used())
        assertEquals("cookie of B", cookie.value)
    }

    @Test
    fun `one that can not be saved leaves the account before in use`() {
        full = true
        signingInB { }
        assertEquals(listOf("@a"), used())
        assertEquals("cookie of A", cookie.value)
        assertEquals("A", settings.values.first { it == "A" || it == "B" })
    }

    @Test
    fun `signing out of all accounts leaves nothing behind`() {
        signOutAtEnd = true
        signingInB { }
        assertEquals("", cookie.value)
        assertEquals("", cookieFile)
        assertFalse(settings.any { "@" in it.key || "@" in it.value })
        assertNull(saved["@b"])
    }
}
