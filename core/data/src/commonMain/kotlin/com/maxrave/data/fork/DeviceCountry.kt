/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.common.SUPPORTED_LOCATION

/** The country the device is set to, two letters; null when it doesn't say. Not the app's language, which is chosen in the app. */
internal expect fun deviceCountry(): String?

/** Whose YouTube Music is shown until the user picks a country: the device's own, or the US where YouTube doesn't list it. */
internal fun contentCountry(device: String? = deviceCountry()): String = device?.uppercase()?.takeIf { it in SUPPORTED_LOCATION.items } ?: "US"
