/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
