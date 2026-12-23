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
package org.simpmusic.fork.sources.account

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.Win32Exception
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.spec.SecretKeySpec

/**
 * On Windows its own protection for the signed-in user (DPAPI). Elsewhere a random key in [keyFile] that
 * only this user can read, which keeps secrets out of a copied accounts file but not from the user's own programs.
 */
fun pcSecretCipher(keyFile: File): SecretCipher =
    if (System.getProperty("os.name").lowercase(Locale.ROOT).startsWith("windows")) WindowsCipher() else AesGcm { keyIn(keyFile) }

private class WindowsCipher : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = Crypt32Util.cryptProtectData(plain)

    override fun decrypt(encrypted: ByteArray): ByteArray? = try {
        Crypt32Util.cryptUnprotectData(encrypted)
    } catch (_: Win32Exception) {
        null
    }
}

private fun keyIn(file: File): SecretKeySpec {
    if (!file.exists()) {
        file.absoluteFile.parentFile?.mkdirs()
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
        Files.createFile(file.toPath(), ownerOnly)
        file.writeBytes(ByteArray(32).also(SecureRandom()::nextBytes))
    }
    return SecretKeySpec(file.readBytes(), "AES")
}
