/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The two models, 26 MB together. They come inside the app; ONNX Runtime reads them from files, so they are laid out in
 * [dir] once.
 *
 * Beat This! final0: github.com/CPJKU/beat_this, code and weights MIT. Converted to ONNX with 8-bit weights.
 * FireRedVAD, audio events: github.com/FireRedTeam/FireRedVAD, Apache-2.0, its own ONNX file. The licence texts are beside them.
 */
class ModelFiles(
    private val dir: File,
    private val inside: (String) -> InputStream? = { ModelFiles::class.java.getResourceAsStream("/models/$it") },
) {
    private class Model(val name: String, val size: Long)

    /** Lays out what is missing; blocks. Throws when it can't, as with a full disk. */
    @Synchronized
    fun ensure() {
        for (model in MODELS) if (!present(model)) layOut(model)
        // a model an older version used
        dir.listFiles()?.filter { file -> MODELS.none { it.name == file.name } }?.forEach { it.delete() }
    }

    fun open() = OnnxModels(File(dir, BEATS.name), File(dir, VOCALS.name))

    private fun present(model: Model) = File(dir, model.name).length() == model.size

    private fun layOut(model: Model) {
        dir.mkdirs()
        val part = File(dir, "${model.name}.part")
        try {
            (inside(model.name) ?: throw IOException("${model.name} is not in the app")).use { from ->
                part.outputStream().use { out ->
                    from.copyTo(out)
                    out.fd.sync()
                }
            }
            if (part.length() != model.size) throw IOException("${model.name} is not whole")
            // renameTo doesn't replace a broken one on Windows
            Files.move(part.toPath(), File(dir, model.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }

    private companion object {
        val BEATS = Model("model_beat_this_final0_q8.onnx", 23_138_816)
        val VOCALS = Model("fireredvad_aed.onnx", 2_390_544)
        val MODELS = listOf(BEATS, VOCALS)
    }
}
