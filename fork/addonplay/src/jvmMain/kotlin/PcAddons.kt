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
package org.simpmusic.fork.addonplay

import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.sources.account.pcSecretCipher
import java.io.File

/** On Windows only this user can decrypt the addresses; elsewhere the key is a file only they can read. */
fun pcAddons(folder: File): AddonSystem = AddonSystem(folder, pcSecretCipher(File(folder, "addons.key")), Decoders.STEREO_ONLY)
