package de.keylio.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Compact, fully offline German language data.
 * Loads the bundled 50k bigram and 50k word-frequency tables once per process.
 */
object GermanPredictionModel {
    private data class Candidate(val word: String, val count: Int)

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Keylio-language-model").apply { isDaemon = true }
    }
    @Volatile private var ready = false
    @Volatile private var loading = false
    @Volatile private var bigrams: Map<String, List<Candidate>> = emptyMap()
    @Volatile private var words: List<String> = emptyList()

    @Synchronized
    fun preload(context: Context, onLoaded: (() -> Unit)? = null) {
        if (ready) {
            onLoaded?.let { Handler(Looper.getMainLooper()).post(it) }
            return
        }
        if (loading) return
        loading = true
        val appContext = context.applicationContext
        executor.execute {
            try {
                val next = HashMap<String, MutableList<Candidate>>(4096)
                appContext.assets.open("de_bigrams_50k.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val parts = line.split('\t')
                        if (parts.size >= 3) {
                            val previous = normalize(parts[0])
                            val candidate = normalize(parts[1])
                            val count = parts[2].toIntOrNull() ?: 0
                            if (previous.isNotBlank() && candidate.matches(WORD_PATTERN) && count > 0) {
                                next.getOrPut(previous) { mutableListOf() }.add(Candidate(candidate, count))
                            }
                        }
                    }
                }
                next.values.forEach { list -> list.sortByDescending { it.count } }
                val dictionary = ArrayList<String>(50000)
                appContext.assets.open("de_word_frequency_50k.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val word = normalize(line.substringBefore(' ').trim())
                        if (word.length >= 2 && word.matches(WORD_PATTERN) && word != "nbsp") dictionary.add(word)
                    }
                }
                bigrams = next
                words = dictionary.distinct()
                ready = true
            } catch (_: Exception) {
                bigrams = emptyMap()
                words = emptyList()
            } finally {
                loading = false
                onLoaded?.let { Handler(Looper.getMainLooper()).post(it) }
            }
        }
    }

    fun nextWords(previous: String, limit: Int = 3): List<String> {
        if (!ready) return emptyList()
        return bigrams[normalize(previous)]?.asSequence()
            ?.map { it.word }?.distinct()?.take(limit)?.toList().orEmpty()
    }

    fun complete(prefix: String, limit: Int = 3): List<String> {
        if (!ready) return emptyList()
        val key = normalize(prefix)
        if (key.length < 2) return emptyList()
        return words.asSequence()
            .filter { it.startsWith(key) && it != key }
            .take(limit)
            .toList()
    }

    fun isReady(): Boolean = ready

    private fun normalize(value: String): String = value.trim().lowercase(Locale.GERMAN)

    private val WORD_PATTERN = Regex("[\\p{L}]+(?:[-'][\\p{L}]+)*")
}
