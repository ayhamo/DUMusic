/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.maxrave.data.io.fileSystem
import com.maxrave.logger.Logger
import okio.Path.Companion.toPath

/**
 * A settings file cut short, by a power cut for example, would stop the app at every start. It starts with the defaults
 * instead, and the damaged file is kept beside the new one. The solution is Prism's (GPL-3.0).
 */
internal fun startOverWhenDamaged(settingsFile: () -> String): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { error ->
        val file = settingsFile()
        Logger.e("Settings", "The settings file is damaged: ${error.message}")
        runCatching { fileSystem().copy(file.toPath(), "$file.damaged".toPath()) }
        emptyPreferences()
    }
