/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import java.math.BigDecimal
import java.util.Locale

internal actual fun forkV2Format(format: String, vararg args: Any?): String = String.format(Locale.US, format, *args)

internal actual fun forkV2PlainString(v: Double): String = BigDecimal.valueOf(v).toPlainString()
