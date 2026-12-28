/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceCountryTest {
    @Test
    fun theDevicesCountryIsShownWhereYouTubeListsIt() {
        assertEquals("DE", contentCountry("DE"))
        assertEquals("VN", contentCountry("vn"))
        for (none in listOf(null, "", "419", "AQ")) assertEquals("US", contentCountry(none))
    }
}
