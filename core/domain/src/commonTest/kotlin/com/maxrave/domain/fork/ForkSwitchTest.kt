/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager.Values.FALSE
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForkSwitchTest {
    @Test
    fun `the app looks for updates until the user turns it off`() {
        assertTrue(isForkSwitchOn(ForkPrefs.AUTO_UPDATE, null))
        assertTrue(isForkSwitchOn(ForkPrefs.AUTO_UPDATE, TRUE))
        assertFalse(isForkSwitchOn(ForkPrefs.AUTO_UPDATE, FALSE))
    }

    @Test
    fun `the other switches are off until the user turns them on`() {
        assertFalse(isForkSwitchOn(ForkPrefs.CROSSFADE_ON_SKIP, null))
        assertTrue(isForkSwitchOn(ForkPrefs.CROSSFADE_ON_SKIP, TRUE))
    }
}
