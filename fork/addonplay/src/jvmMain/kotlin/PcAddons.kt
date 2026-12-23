package org.simpmusic.fork.addonplay

import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.sources.account.pcSecretCipher
import java.io.File

/** On Windows only this user can decrypt the addresses; elsewhere the key is a file only they can read. */
fun pcAddons(folder: File): AddonSystem = AddonSystem(folder, pcSecretCipher(File(folder, "addons.key")), Decoders.STEREO_ONLY)
