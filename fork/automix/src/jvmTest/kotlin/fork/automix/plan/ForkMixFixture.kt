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
package fork.automix.plan

import java.io.File

/**
 * The spec's ready-made mix file named [stem] (spec/automix/mixes/), whatever its `.json` name ends in: mix files are
 * plain `.json`, decided by their content (mix-file.md rules 1 and 8, the user 2026-11-26), and the spec's copies may be
 * renamed. Throws when there is none.
 */
fun mixFixture(spec: File, stem: String): File =
    File(spec, "automix/mixes").listFiles().orEmpty()
        .filter { it.isFile && it.name.startsWith("$stem.") && it.name.endsWith(".json", ignoreCase = true) }
        .minByOrNull { it.name.length } ?: error("no $stem mix file in $spec/automix/mixes")
