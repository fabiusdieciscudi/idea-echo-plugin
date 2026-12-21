package name.fabius10scudi.ideaecho

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Families of words that the author hears as echoes of each other although no rule can
 * relate them: `sedia` / `sedere`, `sala` / `saletta`, `mattino` / `mattinata`.
 *
 * The file is plain UTF-8 text, written by the user and set in the preferences; none is
 * bundled. Each line is a family: two or more words separated by blanks. `#` starts a
 * comment, to the end of the line. Case and decomposed accents do not count, and an
 * apostrophe is dropped (the analyzer splits words on it). A line with fewer than two
 * different words relates nothing and is skipped.
 *
 * ```
 * # sedia, sediamoci, seduto…
 * sedia sedere
 * sala saletta salone
 * ```
 *
 * A word of the text belongs to an entry of a family when it is written there, or when
 * one of its lemmas in the Morph-it! lexicon is: with the lexicon, `sedere` stands for
 * `sediamoci` and `seduto` too. Two words are related when they belong to two different
 * entries of the same family. Forms of a single entry are left to the lexicon rule,
 * which keeps apart forms that begin differently (`vado` / `andare`).
 */
class WordFamilies private constructor(
    /** For each written word, the entries it is: indexes into [familyOfEntry]. */
    private val entriesByWord: Map<String, IntArray>,
    /** The family of each entry. */
    private val familyOfEntry: IntArray,
    /** Number of families read. */
    val size: Int,
) {

    /** True when [w1] and [w2] belong to different entries of one family (see [WordFamilies]). */
    fun related(w1: String, w2: String, lexicon: MorphLexicon?): Boolean {
        val e1 = entriesOf(w1, lexicon)
        if (e1.isEmpty()) return false
        val e2 = entriesOf(w2, lexicon)
        return e1.any { a -> e2.any { b -> a != b && familyOfEntry[a] == familyOfEntry[b] } }
    }

    /** The entries [word] belongs to, as written or through its lemmas. */
    private fun entriesOf(word: String, lexicon: MorphLexicon?): Set<Int> {
        val result = mutableSetOf<Int>()
        entriesByWord[key(word)]?.let { result += it.asList() }
        lexicon?.lemmasOf(word)?.forEach { lemma -> entriesByWord[key(lemma)]?.let { result += it.asList() } }
        return result
    }

    companion object {
        private val APOSTROPHES = Regex("['\u2019]")
        private val BLANKS = Regex("\\s+")

        private fun key(word: String): String = word.lowercase().composed().replace(APOSTROPHES, "")

        /** Reads a families file. Throws [java.io.IOException] when it cannot be read. */
        fun load(path: Path): WordFamilies = parse(Files.readString(path))

        /** Reads families from a stream, which is not closed. */
        fun read(input: InputStream): WordFamilies = parse(input.readBytes().toString(Charsets.UTF_8))

        private fun parse(text: String): WordFamilies {
            val entriesByWord = HashMap<String, MutableList<Int>>()
            val familyOfEntry = ArrayList<Int>()
            var families = 0
            for (line in text.lineSequence()) {
                val words = line.substringBefore('#').trim().split(BLANKS)
                    .map(::key).filter { it.isNotEmpty() }.distinct()
                if (words.size < 2) continue
                for (word in words) {
                    entriesByWord.getOrPut(word) { mutableListOf() } += familyOfEntry.size
                    familyOfEntry += families
                }
                families++
            }
            return WordFamilies(
                entriesByWord.mapValues { it.value.toIntArray() },
                familyOfEntry.toIntArray(),
                families,
            )
        }
    }
}
