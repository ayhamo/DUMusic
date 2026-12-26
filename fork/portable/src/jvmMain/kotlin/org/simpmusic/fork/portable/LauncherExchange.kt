/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Puts the launcher that came with this version in the place of the one in the root, which an update never touches.
 * Not while a new version is on trial: the older one starts with the launcher it knows. Windows lets a running
 * program be renamed but not deleted, so the replaced one goes at the next start.
 */
fun PortableFolder.exchangeLauncher() {
    if (isOnTrial) return
    val shipped = File(root, "app/launcher/${launcher.name}")
    val replaced = File(root, "DUMusic.old.exe")
    val next = File(root, "DUMusic.new.exe")
    // An exchange that was cut off between its two moves.
    if (!launcher.exists() && replaced.exists()) move(replaced, launcher)
    replaced.delete()
    if (!shipped.isFile || !launcher.isFile || replaced.exists() || shipped.readBytes().contentEquals(launcher.readBytes())) return
    try {
        shipped.copyTo(next, overwrite = true)
        move(launcher, replaced)
        try {
            move(next, launcher)
        } catch (e: IOException) {
            move(replaced, launcher)
            throw e
        }
    } finally {
        next.delete()
    }
}

private fun move(
    from: File,
    to: File,
) {
    Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
}
