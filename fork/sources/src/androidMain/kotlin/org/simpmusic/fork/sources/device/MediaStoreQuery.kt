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
package org.simpmusic.fork.sources.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException

/** Asks Android's media library for its songs. */
internal class MediaStoreQuery(private val context: Context) {
    /** Without the permission Android gives an empty list and no error, so it has to be asked first. */
    fun checkPermission() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) throw noPermission()
    }

    fun noPermission() = SourceException(Problem.Permission, "The app may not read the music on this device. Allow it in Android's settings")

    @Suppress("DEPRECATION") // DATA: the only name of a file that survives a rebuilt media library
    fun songs(): List<MediaStoreRow> {
        checkPermission()
        val columns = buildList {
            addAll(listOf(Media._ID, Media.DATA, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.TRACK, Media.YEAR))
            addAll(listOf(Media.DURATION, Media.SIZE, Media.DATE_MODIFIED))
            if (Build.VERSION.SDK_INT >= 30) addAll(listOf(Media.ALBUM_ARTIST, Media.GENRE, Media.BITRATE))
        }
        val cursor = try {
            context.contentResolver.query(SONGS, columns.toTypedArray(), "${Media.IS_MUSIC} != 0", null, null)
        } catch (_: SecurityException) {
            throw noPermission()
        }
        return cursor?.use { rows ->
            generateSequence { if (rows.moveToNext()) rows.row() else null }.filter { it.isLongEnough && it.path.isNotEmpty() }.toList()
        } ?: throw SourceException(Problem.Server, "Android's media library didn't answer")
    }

    @Suppress("DEPRECATION")
    private fun Cursor.row() = MediaStoreRow(
        id = long(Media._ID) ?: 0,
        path = text(Media.DATA).orEmpty(),
        title = text(Media.TITLE),
        artist = text(Media.ARTIST),
        album = text(Media.ALBUM),
        albumArtist = text("album_artist"),
        track = long(Media.TRACK)?.toInt(),
        year = long(Media.YEAR)?.toInt(),
        genre = text("genre"),
        durationMs = long(Media.DURATION),
        sizeBytes = long(Media.SIZE),
        bitRate = long("bitrate")?.toInt(),
        modifiedSeconds = long(Media.DATE_MODIFIED),
    )

    /** Null for a column this Android version doesn't have. */
    private fun Cursor.text(column: String): String? = getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let(::getString)

    private fun Cursor.long(column: String): Long? = getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let(::getLong)

    companion object {
        val SONGS: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
}
