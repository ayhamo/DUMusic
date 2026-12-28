/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.sun.jna.Platform
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

/** Windows' "Country or region", which its language says nothing about; elsewhere the system's formats, then its language. */
internal actual fun deviceCountry(): String? = windowsCountry() ?: System.getProperty("user.country.format") ?: System.getProperty("user.country")

private fun windowsCountry(): String? =
    if (Platform.isWindows()) runCatching { Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, "Control Panel\\International\\Geo", "Name") }.getOrNull() else null
