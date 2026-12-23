package fork.analysis

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The two models' files, 32 MB together, fetched once and checked byte for byte.
 *
 * Beat This! final0: github.com/CPJKU/beat_this, code and weights MIT. Open-Unmix umxhq, vocals: github.com/sigsep/open-unmix-pytorch,
 * weights MIT (zenodo.org/records/3370489). Both converted to ONNX with
 * 8-bit weights.
 */
class ModelFiles(private val dir: File, private val client: OkHttpClient) {
    sealed interface State {
        data object Missing : State

        /** [done] from 0 to 1. */
        data class Fetching(val done: Float) : State

        data object Ready : State

        data class Failed(val why: String) : State
    }

    private class Model(val name: String, val size: Long, val sha256: String)

    private val now = MutableStateFlow(if (MODELS.all(::present)) State.Ready else State.Missing)
    val state: StateFlow<State> = now

    /** Fetches what is missing; blocks. False when it can't. */
    @Synchronized
    fun ensure(): Boolean {
        if (now.value == State.Ready) return true
        try {
            dir.mkdirs()
            var before = 0L
            for (model in MODELS) {
                if (!present(model)) fetch(model) { now.value = State.Fetching((before + it).toFloat() / TOTAL) }
                before += model.size
            }
            now.value = State.Ready
        } catch (e: IOException) {
            now.value = State.Failed(e.message ?: e.javaClass.simpleName)
        }
        return now.value == State.Ready
    }

    fun open() = OnnxModels(File(dir, BEATS.name), File(dir, VOCALS.name))

    private fun present(model: Model) = File(dir, model.name).length() == model.size

    private fun fetch(model: Model, progress: (Long) -> Unit) {
        val part = File(dir, "${model.name}.part")
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(SOURCE + model.name).build()).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                part.outputStream().use { out ->
                    val input = answer.body.byteStream()
                    val buffer = ByteArray(1 shl 16)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        done += n
                        if (done > model.size) throw IOException("${model.name} is longer than it should be")
                        hash.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        progress(done)
                    }
                }
            }
            if (hash.digest().joinToString("") { "%02x".format(it) } != model.sha256) throw IOException("${model.name} is not the file it should be")
            if (!part.renameTo(File(dir, model.name))) throw IOException("${model.name} can't be kept")
        } finally {
            part.delete()
        }
    }

    private companion object {
        const val SOURCE = "https://example.invalid/models/"
        val BEATS = Model("model_beat_this_final0_q8.onnx", 23_138_816, "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd")
        val VOCALS = Model("model_vocals_umxhq_int8.onnx", 9_054_206, "a2be987b55a29bc149d3a6ae99b08175d81f85ee292a8ea21f96c3a473bc94cb")
        val MODELS = listOf(BEATS, VOCALS)
        val TOTAL = MODELS.sumOf { it.size }
    }
}
