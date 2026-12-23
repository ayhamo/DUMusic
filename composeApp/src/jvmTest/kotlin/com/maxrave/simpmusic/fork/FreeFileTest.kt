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
package com.maxrave.simpmusic.fork

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class FreeFileTest {
    @Test
    fun `a file that is there is never handed out`() {
        val dir = createTempDirectory("free-file").toFile()
        try {
            val file = File(dir, "mixes.json")
            assertEquals(file, file.orNextFree())
            file.writeText("first")
            assertEquals(File(dir, "mixes (2).json"), file.orNextFree())
            File(dir, "mixes (2).json").writeText("second")
            assertEquals(File(dir, "mixes (3).json"), file.orNextFree())
        } finally {
            dir.deleteRecursively()
        }
    }
}
