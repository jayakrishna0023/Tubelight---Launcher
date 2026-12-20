package com.nimbus.launcher.ui.pages

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.min

/** Finding apps by name in App Pages: word starts first, then initials, then names with small typos. No Android types. */
internal object AppSearch {
    /** Results at or above this were really typed, not guessed. */
    const val SURE = 500

    private val MARKS = Regex("\\p{Mn}+")
    private fun plain(s: String) = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")

    /** "YouTube Music" -> you, tube, music (and youtube). */
    fun words(name: String): List<String> {
        val out = ArrayList<String>()
        for (part in plain(name).split(Regex("[^\\p{L}\\p{N}]+"))) {
            if (part.isEmpty()) continue
            out += part.lowercase()
            val inner = part.split(Regex("(?<=[\\p{Ll}\\p{N}])(?=\\p{Lu})"))
            if (inner.size > 1) inner.drop(1).forEach { out += it.lowercase() }
        }
        return out
    }

    /** How well [name] matches what was typed; 0 = not at all. */
    fun score(name: String, query: String, pkg: String = ""): Int {
        val q = words(query)
        if (q.isEmpty()) return 0
        val label = plain(name).lowercase().trim()
        val typed = plain(query).lowercase().trim()
        val joined = q.joinToString("")
        val w = words(name)
        if (label == typed) return 1000
        if (label.startsWith(typed)) return 900
        // "go pa" finds Google Pay: every typed word starts a word of the name, in order
        var at = 0
        var first = -1
        if (q.all { t -> val i = (at until w.size).firstOrNull { w[it].startsWith(t) } ?: -1; if (i >= 0) { at = i + 1; if (first < 0) first = i }; i >= 0 }) return 800 - min(first, 9) * 5
        if (q.size > 1 && q.all { t -> w.any { it.startsWith(t) } }) return 740
        val compact = label.filter { it.isLetterOrDigit() }
        if (compact.startsWith(joined)) return 720
        if (joined.length >= 2 && label.split(' ', '-', '&', '.').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }.startsWith(joined)) return 650
        if (joined.length >= 2 && compact.contains(joined)) return 560 - min(compact.indexOf(joined), 40)
        // Small typos: one slip from three letters on, two from six
        if (joined.length >= 3) {
            val allowed = if (joined.length >= 6) 2 else 1
            val best = (w + compact).minOf { typo(joined, it) }
            if (best <= allowed) return 400 - best * 60
        }
        if (joined.length >= 4 && pkg.lowercase().contains(joined)) return 200
        return 0
    }

    /** Fewest slips (wrong, missing, extra or swapped letters) between [q] and the beginning of [word]. The first letter must be right for short words. */
    fun typo(q: String, word: String): Int {
        if (word.isEmpty()) return q.length
        if (q.length < 5 && q[0] != word[0]) return 9
        var best = 9
        for (n in (q.length - 2).coerceAtLeast(1)..min(word.length, q.length + 2)) best = min(best, distance(q, word.take(n)))
        return best
    }

    private fun distance(a: String, b: String): Int {
        if (abs(a.length - b.length) > 2) return 9
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val same = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + same)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    class Found<T>(val item: T, val score: Int)

    /** Best match first; the app opened more wins a tie. Guesses are only shown when nothing better was found. */
    fun <T> find(items: List<T>, query: String, name: (T) -> String, pkg: (T) -> String, use: (T) -> Double, limit: Int = 60): List<Found<T>> {
        if (query.isBlank()) return emptyList()
        val all = items.map { Found(it, score(name(it), query, pkg(it))) }.filter { it.score > 0 }
        val keep = if (all.any { it.score >= SURE }) all.filter { it.score >= SURE } else all
        return keep.sortedWith(compareByDescending<Found<T>> { it.score }.thenByDescending { use(it.item) }.thenBy { name(it.item).length }.thenBy { name(it.item).lowercase() }).take(limit)
    }

    /** The app to open by itself: the only one found, and not just a guess. */
    fun <T> only(found: List<Found<T>>, query: String): T? = found.singleOrNull()?.takeIf { it.score >= SURE && query.trim().length >= 2 }?.item
}

/** Letters for the A to Z rail. */
internal object LetterIndex {
    const val OTHER = '#'

    /** "Écran" -> E, "1mg" -> #. */
    fun of(name: String): Char {
        val c = Normalizer.normalize(name.trim().take(2), Normalizer.Form.NFD).firstOrNull() ?: return OTHER
        return if (c.isLetter()) c.uppercaseChar() else OTHER
    }

    /** Names in rail order: digits and symbols first, then A to Z with accented letters beside their plain ones. */
    fun <T> sorted(items: List<T>, name: (T) -> String): List<T> =
        items.map { Triple(it, of(name(it)), Normalizer.normalize(name(it), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()) }
            .sortedWith(compareBy({ it.second != OTHER }, { it.second }, { it.third })).map { it.first }

    /** First position of every letter in [names], which must be in rail order. */
    fun positions(names: List<String>): LinkedHashMap<Char, Int> {
        val out = LinkedHashMap<Char, Int>()
        names.forEachIndexed { i, n -> out.putIfAbsent(of(n), i) }
        return out
    }
}
