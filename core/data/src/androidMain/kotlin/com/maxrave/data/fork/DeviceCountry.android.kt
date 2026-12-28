/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import android.content.res.Resources

/** The phone's own: Locale.getDefault() has the app's language once one is chosen. */
internal actual fun deviceCountry(): String? = Resources.getSystem().configuration.locales.get(0)?.country
