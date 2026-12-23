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
package fork.analysis

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Both models, loaded for one song and let go again: they take tens of megabytes. */
class OnnxModels(beatFile: File, vocalFile: File) : Closeable {
    private val beat = lazy { open(beatFile) }
    private val vocal = lazy { open(vocalFile) }

    val beats =
        object : BeatModel {
            override fun run(bands: FloatArray, frames: Int): BeatModel.Curves {
                val shape = longArrayOf(1, frames.toLong(), bands.size.toLong() / frames)
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(bands), shape).use { input ->
                    beat.value.run(mapOf(beat.value.inputNames.first() to input)).use { out ->
                        return BeatModel.Curves(floats(out, 0), floats(out, 1))
                    }
                }
            }
        }

    val vocals =
        object : VocalModel {
            override fun run(fill: (put: (Int, Float) -> Unit) -> Unit, read: (mix: (Int) -> Float, vocals: (Int) -> Float) -> Unit) {
                val size = 2 * VocalSpectrogram.BINS * VocalSinger.FRAMES
                val mix = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                fill { i, v -> mix.put(i, v) }
                val shape = longArrayOf(1, 2, VocalSpectrogram.BINS.toLong(), VocalSinger.FRAMES.toLong())
                OnnxTensor.createTensor(environment, mix, shape).use { input ->
                    vocal.value.run(mapOf(vocal.value.inputNames.first() to input)).use { out ->
                        val voice = (out[0] as OnnxTensor).floatBuffer
                        read(mix::get, voice::get)
                    }
                }
            }
        }

    private fun floats(out: OrtSession.Result, i: Int): FloatArray = (out[i] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) }

    override fun close() {
        if (beat.isInitialized()) beat.value.close()
        if (vocal.isInitialized()) vocal.value.close()
    }

    private companion object {
        val environment: OrtEnvironment by lazy {
            // it would report to Microsoft otherwise
            OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
        }

        fun open(file: File): OrtSession =
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(THREADS)
                options.setInterOpNumThreads(1)
                // keep no memory between runs, and don't burn CPU while waiting for work
                options.setCPUArenaAllocator(false)
                options.setMemoryPatternOptimization(false)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                environment.createSession(file.path, options)
            }

        const val THREADS = 2
    }
}
