/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    internal companion object {
        /** For the test. */
        var reportsOff: () -> Unit = { OnnxReports.off() }

        /** The only way to ONNX Runtime: whatever loads its library takes this first. */
        private val environment: OrtEnvironment by lazy {
            reportsOff()
            OrtEnvironment.getEnvironment().also { it.setTelemetry(false) } // the second lock
        }

        private fun open(file: File): OrtSession {
            val environment = environment
            return OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(THREADS)
                options.setInterOpNumThreads(1)
                // keep no memory between runs, and don't burn CPU while waiting for work
                options.setCPUArenaAllocator(false)
                options.setMemoryPatternOptimization(false)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                environment.createSession(file.path, options)
            }
        }

        private const val THREADS = 2
    }
}
