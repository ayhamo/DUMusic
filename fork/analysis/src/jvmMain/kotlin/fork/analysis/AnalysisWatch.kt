/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.AnalysisProgress
import com.maxrave.domain.fork.AnalysisProgress.Stage
import com.maxrave.domain.fork.QueueAnalysis
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What the analyses are doing, for the overview to show. */
class AnalysisWatch(
    internal val bands: BandStore,
    /** Whether a song is analysed. May read its file the first time. */
    private val has: (String) -> Boolean,
    private val most: Int = 0,
    /** Starts or stops the analysis of the whole queue. */
    private val analyseAll: (Boolean) -> Unit,
) {
    private enum class Result { BEFORE, NOW, FAILED, TOO_LONG }

    private val stages = ConcurrentHashMap<String, AnalysisProgress>()
    private val count = MutableStateFlow(0)

    @Volatile
    private var wanted = emptyList<String>()

    /** The songs of the last analysis of the whole queue, and what became of them. */
    @Volatile
    private var songs = emptySet<String>()
    private val results = HashMap<String, Result>()

    @Volatile
    private var queue = QueueAnalysis(QueueAnalysis.State.IDLE, most = most)

    /** Looks again for what is missing. */
    internal var again: () -> Unit = {}

    /** Goes up with every step. */
    val changes: StateFlow<Int> get() = count

    /** Whether the overview is open. */
    fun shown(on: Boolean) {
        if (on) {
            again()
            changed()
        } else {
            bands.forget()
        }
    }

    internal fun want(ids: List<String>) {
        if (ids == wanted) return
        wanted = ids
        synchronized(this) {
            // how it ended is of no use for another queue
            val ended = queue.state == QueueAnalysis.State.FINISHED || queue.state == QueueAnalysis.State.STOPPED
            if (ended && ids.any { it.isNotBlank() && it !in songs }) none()
        }
        changed()
    }

    internal fun at(id: String, stage: Stage, reason: String? = null) {
        stages[id] = AnalysisProgress(stage, reason)
        when (stage) {
            Stage.FAILED -> ended(id, Result.FAILED)
            Stage.TOO_LONG -> ended(id, Result.TOO_LONG)
            else -> {}
        }
        changed()
    }

    /** Done, or no longer wanted. */
    internal fun over(id: String) {
        stages.remove(id)
        changed()
    }

    internal fun analysed(id: String) {
        ended(id, Result.NOW)
        over(id)
    }

    private fun changed() = count.update { it + 1 }

    fun of(id: String): AnalysisProgress? = if (has(id)) null else stages[id] ?: AnalysisProgress(Stage.WAITING).takeIf { id in wanted || isToCome(id) }

    @Synchronized
    private fun isToCome(id: String) = queue.state == QueueAnalysis.State.RUNNING && id in songs && id !in results

    fun analyseQueue(on: Boolean) {
        synchronized(this) {
            if (on == (queue.state == QueueAnalysis.State.RUNNING)) return
            if (on) {
                none()
                queue = queue.copy(state = QueueAnalysis.State.RUNNING)
            } else if (songs.isNotEmpty()) {
                queue = queue.copy(state = QueueAnalysis.State.STOPPED, waiting = false)
            } else {
                none()
            }
            analyseAll(on)
        }
        changed()
    }

    private fun none() {
        songs = emptySet()
        results.clear()
        queue = QueueAnalysis(QueueAnalysis.State.IDLE, most = most)
    }

    /** The queue was read: [begin] gets the songs of it that have no analysis. Nothing when it was stopped meanwhile. */
    internal fun read(ids: List<String>, begin: (List<String>) -> Unit) {
        val good = ids.filterTo(HashSet(), has) // reads files, so not while others wait
        synchronized(this) {
            if (queue.state != QueueAnalysis.State.RUNNING || songs.isNotEmpty()) return
            songs = LinkedHashSet(ids)
            for (id in good) results[id] = Result.BEFORE
            if (songs.isEmpty()) none() else counted()
            if (queue.state == QueueAnalysis.State.RUNNING) begin(songs.filter { it !in good })
        }
        changed()
    }

    /** Whether [id] was tried already since the queue was read. */
    @Synchronized
    internal fun isDone(id: String) = id in results

    /** Analysed without this analysis of the queue. */
    internal fun wasGood(id: String) {
        ended(id, Result.BEFORE)
        changed()
    }

    /** None of the songs left can be analysed. */
    internal fun giveUp() {
        synchronized(this) {
            for (id in songs) results.getOrPut(id) { Result.FAILED }
            counted()
        }
        changed()
    }

    /** A mix is playing, and the analysis of the queue waits for its end. */
    internal fun waits(on: Boolean) {
        synchronized(this) {
            if (queue.state != QueueAnalysis.State.RUNNING || queue.waiting == on) return
            queue = queue.copy(waiting = on)
        }
        changed()
    }

    /** The song that is being analysed when the user stops still counts. */
    @Synchronized
    private fun ended(id: String, result: Result) {
        if (id !in songs || queue.state == QueueAnalysis.State.FINISHED) return
        if (result == Result.BEFORE && id in results) return
        results[id] = result
        counted()
    }

    private fun counted() {
        val counts = results.values.groupingBy { it }.eachCount()
        queue =
            queue.copy(
                state = if (queue.state == QueueAnalysis.State.RUNNING && results.size == songs.size) QueueAnalysis.State.FINISHED else queue.state,
                before = counts[Result.BEFORE] ?: 0,
                now = counts[Result.NOW] ?: 0,
                failed = counts[Result.FAILED] ?: 0,
                tooLong = counts[Result.TOO_LONG] ?: 0,
                all = songs.size,
            )
        if (queue.state == QueueAnalysis.State.FINISHED) {
            queue = queue.copy(waiting = false)
            analyseAll(false)
        }
    }

    fun queue(): QueueAnalysis = queue

    companion object {
        /** That of [UpcomingSongs]; there is one queue. */
        val current = MutableStateFlow<AnalysisWatch?>(null)
    }
}
