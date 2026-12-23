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
package com.maxrave.media3.fork.own

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.OwnCovers
import org.simpmusic.fork.sources.media.holdsMessage
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/** Gives Android Auto the covers of the user's own music, which need the server's login. Pictures only, and only to the car's apps. */
class OwnCoverProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/*"

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        val caller = callingPackage // Android itself vouches for this name
        if (mode != "r" || (caller != context.packageName && caller !in CAR_APPS)) throw FileNotFoundException("Not for this app")
        val cover = uri.lastPathSegment?.let(SourceKey::parse)?.takeIf { it.kind == ItemKind.Cover } ?: throw FileNotFoundException()
        val file = File(File(context.cacheDir, "owncovers").apply { mkdirs() }, name(cover))
        // A server's error, stored as the picture by an older version.
        if (file.exists() && file.holdsMessage()) file.delete()
        if (!file.exists()) fetch(cover, file)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun fetch(
        cover: SourceKey,
        file: File,
    ) {
        val covers = GlobalContext.getOrNull()?.get<OwnCovers>() ?: throw FileNotFoundException()
        val bytes =
            try {
                runBlocking { withTimeoutOrNull(TIMEOUT_MS) { covers.load(covers.locate(cover, SIZE_PX)) } }
            } catch (_: IOException) {
                null
            } ?: throw FileNotFoundException()
        file.parentFile?.listFiles()?.takeIf { it.size >= MOST }?.sortedBy { it.lastModified() }?.take(MOST / 2)?.forEach { it.delete() }
        // Two requests for one cover may come at once, and none may read half a picture.
        val part = File.createTempFile("cover", null, file.parentFile)
        part.writeBytes(bytes)
        if (!part.renameTo(file)) part.delete()
    }

    private fun name(cover: SourceKey) =
        MessageDigest.getInstance("SHA-256").digest(cover.toString().encodeToByteArray()).joinToString("") { "%02x".format(it) }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        val CAR_APPS =
            setOf(
                "com.google.android.projection.gearhead", // Android Auto
                "com.google.android.carassistant",
                "com.google.android.googlequicksearchbox",
                "com.android.car.media", // cars that run Android themselves
                "com.android.car.carlauncher",
            )
        const val SIZE_PX = 320
        const val TIMEOUT_MS = 15_000L
        const val MOST = 400
    }
}
