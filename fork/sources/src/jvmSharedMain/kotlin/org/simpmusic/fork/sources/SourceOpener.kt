/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources

import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.account.SourceAccount
import org.simpmusic.fork.sources.emby.EmbyClient
import org.simpmusic.fork.sources.emby.EmbySource
import org.simpmusic.fork.sources.files.FileSource
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.http.webAddress
import org.simpmusic.fork.sources.jellyfin.JellyfinSource
import org.simpmusic.fork.sources.jellyfin.jellyfinClient
import org.simpmusic.fork.sources.jellyfin.signIn
import org.simpmusic.fork.sources.navidrome.NavidromeSource
import org.simpmusic.fork.sources.navidrome.translated
import org.simpmusic.fork.sources.plex.PlexClient
import org.simpmusic.fork.sources.plex.PlexSource
import org.simpmusic.fork.sources.smb.SmbAddress
import org.simpmusic.fork.sources.smb.SmbTree
import org.simpmusic.fork.sources.smb.SmbjShare
import org.simpmusic.fork.sources.webdav.WebDavTree
import org.simpmusic.fork.subsonic.SubsonicClient
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.Credentials
import java.io.File
import java.util.UUID

/** Knows how each [SourceKind] signs in and opens. The one place to add another kind. */
internal class SourceOpener(private val folder: File, http: OkHttpClient, private val device: DeviceSource) {
    private val http = http.forSources()

    /** Never closed: that would do nothing but stop the shared [http]. */
    private val engine = OkHttp.create { preconfigured = this@SourceOpener.http }

    /** The account for [login] and the secret to keep, once the source has accepted it. */
    suspend fun signIn(login: SourceLogin, replaces: SourceAccount?): Pair<SourceAccount, Secret> {
        val address = cleanAddress(login)
        val account = SourceAccount(
            id = replaces?.id ?: SourceAccount.idFor(login.kind, address, login.username.trim()),
            kind = login.kind,
            name = login.name,
            address = address,
            username = login.username.trim(),
            folders = login.folders,
            deviceId = if (login.kind in NAMED_DEVICES) replaces?.deviceId ?: UUID.randomUUID().toString() else null,
        )
        val (signedIn, secret) = exchangePassword(account, login.secret)
        open(signedIn, secret).use { it.check() }
        return signedIn to secret
    }

    /** Jellyfin and Emby give a token for the password, which then isn't kept anywhere. */
    private suspend fun exchangePassword(account: SourceAccount, password: Secret): Pair<SourceAccount, Secret> = when (account.kind) {
        SourceKind.Jellyfin -> {
            val login = jellyfinClient(http, account.address, account.deviceId!!, token = null).signIn(account.username, password)
            account.copy(userId = login.userId) to login.token
        }
        SourceKind.Emby -> {
            val login = emby(account, token = null).signIn(account.username, password)
            account.copy(userId = login.user.id) to Secret(login.token)
        }
        else -> account to password
    }

    fun open(account: SourceAccount, secret: Secret): MusicSource = when (account.kind) {
        SourceKind.Device -> device.open(account, indexFile(account.id))
        SourceKind.Navidrome -> navidrome(account, secret)
        SourceKind.WebDav -> {
            val tree = WebDavTree(webAddress(account.address), account.username, secret.value, http)
            FileSource(account.info, tree, indexFile(account.id), parallel = 6)
        }
        SourceKind.Smb -> {
            val address = SmbAddress.parse(account.address)
            val tree = SmbTree(address.folder) { SmbjShare.connect(address, account.username, secret.value) }
            FileSource(account.info, tree, indexFile(account.id))
        }
        SourceKind.Jellyfin -> {
            val client = jellyfinClient(http, account.address, account.deviceId!!, secret)
            JellyfinSource(account.info, client, account.userId!!, playsFile(account.id))
        }
        SourceKind.Emby -> EmbySource(account.info, emby(account, secret), account.userId!!, playsFile(account.id))
        SourceKind.Plex -> {
            val client = PlexClient(webAddress(account.address), account.deviceId!!, secret, http)
            PlexSource(account.info, client, playsFile(account.id))
        }
    }

    fun filesOf(id: String): List<File> = listOf(indexFile(id), playsFile(id))

    private fun navidrome(account: SourceAccount, secret: Secret): MusicSource = translated {
        val credentials = Credentials.Password(account.username, secret.value)
        val client = SubsonicClient(ServerAddress.of(account.address), credentials, engine = engine)
        NavidromeSource(account.info, client, account.username, playsFile(account.id))
    }

    private fun emby(account: SourceAccount, token: Secret?) =
        EmbyClient(webAddress(account.address), account.deviceId!!, token, http)

    /** The same text however it was typed or copied from the server's own page, because the account's id is made from it. */
    private fun cleanAddress(login: SourceLogin): String = when (login.kind) {
        SourceKind.Device -> ""
        SourceKind.Smb -> SmbAddress.parse(login.address).toString()
        SourceKind.Jellyfin, SourceKind.Emby, SourceKind.Plex -> webAddress(login.address, "/web/index.html", "/web").toString().trimEnd('/')
        SourceKind.Navidrome, SourceKind.WebDav -> webAddress(login.address).toString().trimEnd('/')
    }

    private fun indexFile(id: String) = File(folder, "$id.songs.json")

    private fun playsFile(id: String) = File(folder, "$id.plays.json")

    private companion object {
        val NAMED_DEVICES = setOf(SourceKind.Jellyfin, SourceKind.Emby, SourceKind.Plex)
    }
}
