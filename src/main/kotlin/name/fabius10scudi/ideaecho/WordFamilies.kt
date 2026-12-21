package name.fabius10scudi.ideaecho

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Families of words that the author hears as echoes of each other although no rule can
 * relate them: `sedia` / `sedere`, `sala` / `saletta`, `mattino` / `mattinata`; and
 * exclusions, words that a rule relates but that are never heard as echoes of each other:
 * `san` / `sapere`.
 *
 * The file is plain UTF-8 text, written by the user and set in the preferences; none is
 * bundled. `#` starts a comment, to the end of the line. Case and decomposed accents do
 * not count, and an apostrophe is dropped (the analyzer splits words on it).
 *
 * ```
 * # sedia, siede, seduto…
 * sedia sedere
 * sala saletta salone
 * # 'san' is 'santo' far more often than 'sanno'.
 * san ! sapere
 * ```
 *
 * A line without `!` is a family: two or more different words separated by blanks. A line
 * with one `!` is an exclusion: the words before it are never echoes of the words after it.
 * Any other line that is not blank or a comment (a single word, an empty side, two `!`) is
 * wrong: it is left out, and listed in [problems]; the other lines are used all the same.
 *
 * A word of the text belongs to a word of the file when it is written there, or when one
 * of its lemmas in the Morph-it! lexicon is: with the lexicon, `sedere` stands for `siede`
 * and `seduto` too, and `sapere` for `sapeva` and `sanno`.
 *
 * Two words are related when they belong to two different words of one family. Forms of a
 * single word are left to the lexicon rule, which keeps apart forms that begin
 * differently (`vado` / `andare`). Two words are excluded when they belong to the two
 * sides of one exclusion; an exclusion wins over every rule, families included, but not
 * over identity: `San` is still an echo of `san`.
 */
class WordFamilies private constructor(
    /** For each written word, the entries it is: indexes into [familyOfEntry]. */
    private val entriesByWord: Map<String, IntArray>,
    /** The family of each entry. */
    private val familyOfEntry: IntArray,
    /** For each written word, the sides of exclusions it is on: exclusion index × 2, + 1 after the `!`. */
    private val sidesByWord: Map<String, IntArray>,
    /** Number of families read. */
    val size: Int,
    /** Number of exclusions read. */
    val exclusions: Int,
    /** The lines left out because they are wrong, in file order; empty when all are right. */
    val problems: List<LineProblem>,
) {

    /** True when [w1] and [w2] belong to different entries of one family (see [WordFamilies]). */
    fun related(w1: String, w2: String, lexicon: MorphLexicon?): Boolean {
        val e1 = lookup(entriesByWord, w1, lexicon)
        if (e1.isEmpty()) return false
        val e2 = lookup(entriesByWord, w2, lexicon)
        return e1.any { a -> e2.any { b -> a != b && familyOfEntry[a] == familyOfEntry[b] } }
    }

    /** True when [w1] and [w2] belong to the two sides of one exclusion (see [WordFamilies]). */
    fun excluded(w1: String, w2: String, lexicon: MorphLexicon?): Boolean {
        val s1 = lookup(sidesByWord, w1, lexicon)
        if (s1.isEmpty()) return false
        val s2 = lookup(sidesByWord, w2, lexicon)
        return s1.any { (it xor 1) in s2 } // the same exclusion, the other side
    }

    /** What [word] is in [map], as written or through its lemmas. */
    private fun lookup(map: Map<String, IntArray>, word: String, lexicon: MorphLexicon?): Set<Int> {
        val result = mutableSetOf<Int>()
        map[key(word)]?.let { result += it.asList() }
        lexicon?.lemmasOf(word)?.forEach { lemma -> map[key(lemma)]?.let { result += it.asList() } }
        return result
    }

    /** What is wrong with a line of the file. */
    enum class Problem {
        /** A family of fewer than two different words. */
        SINGLE_WORD,

        /** An exclusion with no word before or after the `!`. */
        EMPTY_SIDE,

        /** More than one `!` on a line. */
        SEVERAL_EXCLUSIONS,
    }

    /** A line that is neither a family nor an exclusion; [lineNumber] counts from 1. */
    data class LineProblem(val lineNumber: Int, val line: String, val problem: Problem) {
        override fun toString() = "line $lineNumber, ${problem.name.lowercase().replace('_', ' ')}: ${line.trim()}"
    }

    companion object {
        private val APOSTROPHES = Regex("['\u2019]")
        private val BLANKS = Regex("\\s+")
        private const val EXCLUSION = '!'

        private fun key(word: String): String = word.lowercase().composed().replace(APOSTROPHES, "")

        private fun words(text: String): List<String> =
            text.trim().split(BLANKS).map(::key).filter { it.isNotEmpty() }.distinct()

        /** Reads a families file. Throws [java.io.IOException] when it cannot be read; wrong lines go to [problems]. */
        fun load(path: Path): WordFamilies = parse(Files.readString(path))

        /** Reads families from a stream, which is not closed; wrong lines go to [problems]. */
        fun read(input: InputStream): WordFamilies = parse(input.readBytes().toString(Charsets.UTF_8))

        private fun parse(text: String): WordFamilies {
            val entriesByWord = HashMap<String, MutableList<Int>>()
            val familyOfEntry = ArrayList<Int>()
            val sidesByWord = HashMap<String, MutableList<Int>>()
            var families = 0
            var exclusions = 0
            val problems = mutableListOf<LineProblem>()
            for ((index, line) in text.lineSequence().withIndex()) {
                val content = line.substringBefore('#')
                if (EXCLUSION in content) {
                    val sides = content.split(EXCLUSION).map(::words)
                    val problem = when {
                        sides.size != 2 -> Problem.SEVERAL_EXCLUSIONS
                        sides.any { it.isEmpty() } -> Problem.EMPTY_SIDE
                        else -> null
                    }
                    if (problem != null) {
                        problems += LineProblem(index + 1, line, problem)
                        continue
                    }
                    sides.forEachIndexed { side, sideWords ->
                        for (word in sideWords) sidesByWord.getOrPut(word) { mutableListOf() } += exclusions * 2 + side
                    }
                    exclusions++
                    continue
                }
                val family = words(content)
                if (family.isEmpty()) continue // blank, or only a comment
                if (family.size < 2) {
                    problems += LineProblem(index + 1, line, Problem.SINGLE_WORD)
                    continue
                }
                for (word in family) {
                    entriesByWord.getOrPut(word) { mutableListOf() } += familyOfEntry.size
                    familyOfEntry += families
                }
                families++
            }
            return WordFamilies(
                entriesByWord.mapValues { it.value.toIntArray() },
                familyOfEntry.toIntArray(),
                sidesByWord.mapValues { it.value.toIntArray() },
                families,
                exclusions,
                problems,
            )
        }
    }
}
