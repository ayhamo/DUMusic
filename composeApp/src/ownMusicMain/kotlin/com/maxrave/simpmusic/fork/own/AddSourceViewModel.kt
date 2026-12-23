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
package com.maxrave.simpmusic.fork.own

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.PlexSignInFactory
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.SourceLogin
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.account.SourceAccount
import org.simpmusic.fork.sources.plex.PlexServer

/** What the add and edit form shows. The password is only here while the form is open. */
data class SourceForm(
    val kind: SourceKind? = null,
    val replaces: SourceAccount? = null,
    val name: String = "",
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val folders: List<String> = emptyList(),
    val plexServers: List<PlexServer>? = null,
    val waitingForPlex: Boolean = false,
    val busy: Boolean = false,
    val problem: String? = null,
    val done: Boolean = false,
) {
    // A data class would print the password.
    override fun toString() = "SourceForm($kind)"
}

/** Adds a source or changes one. Nothing is kept before the source has accepted it. */
class AddSourceViewModel(
    private val own: OwnSources,
    private val plex: PlexSignInFactory,
) : ViewModel() {
    private val _form = MutableStateFlow(SourceForm())
    val form: StateFlow<SourceForm> = _form.asStateFlow()
    private var job: Job? = null

    fun open(account: SourceAccount?) {
        job?.cancel()
        _form.value =
            if (account == null) {
                SourceForm()
            } else {
                SourceForm(account.kind, account, account.name, account.address, account.username, folders = account.folders)
            }
    }

    fun choose(
        kind: SourceKind,
        name: String,
        folders: List<String>,
    ) = _form.update { SourceForm(kind = kind, name = name, folders = folders) }

    fun edit(change: (SourceForm) -> SourceForm) = _form.update { change(it).copy(problem = null) }

    fun close() {
        job?.cancel()
        _form.value = SourceForm()
    }

    fun save(problemWithout: String? = null) {
        val form = _form.value
        if (form.kind == null || form.busy) return
        if (problemWithout != null) return _form.update { it.copy(problem = problemWithout) }
        val login = SourceLogin(form.kind, form.name.trim(), form.address, form.username, Secret(form.password), form.folders)
        run {
            own.add(login, form.replaces)
            _form.value = SourceForm(done = true)
        }
    }

    /** Lets the user sign in on plex.tv; [openPage] shows the page in the browser. */
    fun signInToPlex(openPage: (String) -> Unit) =
        run {
            val signIn = plex.create()
            val attempt = signIn.start()
            _form.update { it.copy(waitingForPlex = true) }
            openPage(attempt.page)
            var token: Secret? = null
            repeat(PLEX_TRIES) {
                if (token == null) {
                    delay(PLEX_PAUSE_MS)
                    token =
                        try {
                            signIn.token(attempt)
                        } catch (e: SourceException) {
                            // While the browser is in front, the phone may have no connection for a moment.
                            if (e.problem != Problem.Unreachable) throw e
                            null
                        }
                }
            }
            val servers = token?.let { signIn.servers(it) }
            _form.update { it.copy(waitingForPlex = false, plexServers = servers) }
        }

    fun choosePlexServer(server: PlexServer) {
        val form = _form.value
        run {
            var last: SourceException? = null
            // The first address that answers from here: at home the local one, else Plex's own way in.
            for (address in server.addresses) {
                try {
                    own.add(SourceLogin(SourceKind.Plex, form.name.trim().ifEmpty { server.name }, address, secret = server.token), form.replaces)
                    _form.value = SourceForm(done = true)
                    return@run
                } catch (e: SourceException) {
                    last = e
                }
            }
            last?.let { throw it }
        }
    }

    private fun run(work: suspend () -> Unit) {
        job?.cancel()
        _form.update { it.copy(busy = true, problem = null) }
        job =
            viewModelScope.launch {
                try {
                    work()
                    _form.update { it.copy(busy = false) }
                } catch (e: SourceException) {
                    _form.update { it.copy(busy = false, waitingForPlex = false, problem = e.message) }
                }
            }
    }

    private companion object {
        const val PLEX_PAUSE_MS = 2_000L
        const val PLEX_TRIES = 150
    }
}
