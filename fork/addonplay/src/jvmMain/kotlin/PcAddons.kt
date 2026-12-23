/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.sources.account.pcSecretCipher
import java.io.File

/** On Windows only this user can decrypt the addresses; elsewhere the key is a file only they can read. */
fun pcAddons(folder: File): AddonSystem = AddonSystem(folder, pcSecretCipher(File(folder, "addons.key")), Decoders.STEREO_ONLY)
