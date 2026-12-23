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

/**
 * The two models, 32 MB together. They come inside the app; ONNX Runtime reads them from files, so they are laid out in
 * [dir] once.
 *
 * Beat This! final0: github.com/CPJKU/beat_this, code and weights MIT. Open-Unmix umxhq, vocals: github.com/sigsep/open-unmix-pytorch,
 * weights MIT (zenodo.org/records/3370489). Both converted to ONNX with 8-bit weights. The licence texts are beside them.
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
    }

    fun open() = OnnxModels(File(dir, BEATS.name), File(dir, VOCALS.name))

    private fun present(model: Model) = File(dir, model.name).length() == model.size

    private fun layOut(model: Model) {
        dir.mkdirs()
        val part = File(dir, "${model.name}.part")
        try {
            (inside(model.name) ?: throw IOException("${model.name} is not in the app")).use { from -> part.outputStream().use { from.copyTo(it) } }
            if (part.length() != model.size) throw IOException("${model.name} is not whole")
            if (!part.renameTo(File(dir, model.name))) throw IOException("${model.name} can't be kept")
        } finally {
            part.delete()
        }
    }

    private companion object {
        val BEATS = Model("model_beat_this_final0_q8.onnx", 23_138_816)
        val VOCALS = Model("model_vocals_umxhq_int8.onnx", 9_054_206)
        val MODELS = listOf(BEATS, VOCALS)
    }
}
