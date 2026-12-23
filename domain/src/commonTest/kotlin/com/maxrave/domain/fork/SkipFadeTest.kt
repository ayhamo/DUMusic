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

package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkipFadeTest {
    @Test
    fun `uses the chosen length and a plain one for Automix`() {
        assertEquals(3000, SkipFade.durationMs(3000))
        assertEquals(5000, SkipFade.durationMs(DataStoreManager.CROSSFADE_DURATION_AUTO))
    }

    @Test
    fun `a song that ended or has no length is not blended out of`() {
        assertTrue(SkipFade.enoughLeft(positionMs = 60_000, lengthMs = 180_000))
        assertFalse(SkipFade.enoughLeft(positionMs = 180_000, lengthMs = 180_000))
        assertFalse(SkipFade.enoughLeft(positionMs = 0, lengthMs = 0))
    }
}
