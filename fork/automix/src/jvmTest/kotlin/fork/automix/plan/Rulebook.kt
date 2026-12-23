/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import java.io.File
import org.junit.Assume

/** The planner's rulebook (the extension's `spec/` folder), or a skipped test when RULEBOOK_SPEC doesn't name it. */
fun rulebookDir(): File {
    val dir = File(System.getenv("RULEBOOK_SPEC").orEmpty().ifBlank { "/spec" })
    Assume.assumeTrue("no rulebook at $dir (-PrulebookSpec=<folder>)", File(dir, "automix/editor-cases.json").isFile)
    return dir
}
