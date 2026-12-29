package org.tomasino.stutter.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.tomasino.stutter.tokenizer.Token

/** Everything that decides which words a chapter has. */
internal data class ChapterKey(
    val document: OpenDocument,
    val chapterIndex: Int,
    val maxWordLength: Int,
    val languageTag: String?,
)

/**
 * Splits chapters into words. Everyone who needs a chapter shares the same work, and the chapter
 * the reader waits for goes first, then the one after it, then counting. Keeps the words of those
 * two chapters only. Must be used from the thread of [scope]; [tokenize] runs on [dispatcher], and
 * returns null when a chapter cannot be read.
 */
internal class ChapterLoader(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val tokenize: suspend (ChapterKey) -> List<Token>?,
) {
    private class Work(val key: ChapterKey, val result: Deferred<List<Token>?>)

    private var requested: Work? = null
    private var next: Work? = null
    private var counted: Work? = null

    /** The words of a chapter that is about to be read. Stops all work for other chapters. */
    suspend fun load(key: ChapterKey): List<Token>? {
        val work = workFor(key)
        val others = listOf(requested, next, counted)
        requested = work
        next = null
        counted = null
        others.forEach(::cancelIfUnused)
        val tokens = work.result.await()
        // Reading may work the next time.
        if (tokens == null && requested === work) requested = null
        return tokens
    }

    /** Prepares a chapter that will probably be read soon. */
    fun prefetch(key: ChapterKey) {
        val previous = next
        next = workFor(key)
        cancelIfUnused(previous)
    }

    /** Waits until no chapter to be read needs the thread. Starts again when one interrupts it. */
    suspend fun count(key: ChapterKey): ChapterTiming {
        while (true) {
            awaitMoreUrgentWork(key)
            val work = workFor(key)
            if (work !== requested && work !== next) counted = work
            try {
                val tokens = work.result.await().orEmpty()
                return withContext(dispatcher) { ChapterTiming(tokens) }
            } catch (_: CancellationException) {
                // Either this caller was cancelled, or only the work was, by a more urgent chapter.
                currentCoroutineContext().ensureActive()
            } finally {
                if (counted === work) {
                    counted = null
                    cancelIfUnused(work)
                }
            }
        }
    }

    /** Forgets everything, for another document. */
    fun clear() {
        val all = listOf(requested, next, counted)
        requested = null
        next = null
        counted = null
        all.forEach(::cancelIfUnused)
    }

    private suspend fun awaitMoreUrgentWork(key: ChapterKey) {
        while (true) {
            val urgent = listOfNotNull(requested, next).firstOrNull { it.key != key && it.result.isActive } ?: return
            urgent.result.join()
        }
    }

    private fun workFor(key: ChapterKey): Work =
        listOfNotNull(requested, next, counted).firstOrNull { it.key == key && !it.result.isCancelled }
            ?: Work(key, scope.async(dispatcher) { tokenize(key) })

    private fun cancelIfUnused(work: Work?) {
        if (work != null && work !== requested && work !== next && work !== counted) work.result.cancel()
    }
}
