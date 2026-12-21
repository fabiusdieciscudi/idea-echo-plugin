package name.fabius10scudi.ideaecho

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Passages from the manuscript, analysed with the author's own configuration (the YAML file
 * of the book, copied below as it was on 21 December 2026), where every occurrence of the
 * listed words should be reported as an echo.
 *
 * Unlike [RepetitionAnalyzerTest], the filters are not neutral: the minimum length, the
 * ignored words and the per-word windows all apply, and the stemmer and the common-prefix
 * rule are off, so only identical words, the lexicon (here none) and the word families are
 * grouped. The families file of the tests stands in for the author's, which is not in the
 * YAML file but in the IDE preferences.
 */
@RunWith(Parameterized::class)
class UserConfigEchoTest(
    @Suppress("unused") private val name: String,
    private val text: String,
    private val words: List<String>,
) {

    companion object {
        private val CASES = listOf(
            arrayOf(
                "the third 'aveva'",
                "    Quel nome non era ignoto a \\Jacques, ma --- forse proprio perché l'artista non aveva " +
                    "seminato nella sua piccola patria --- non vi aveva mai prestato troppa attenzione.\n" +
                    "   Com'era già accaduto a \\frenchname{Cotignac}, l'italiano indirettamente gli " +
                    "rammentava che aveva sempre nuove cose da imparare.\n",
                listOf("aveva"),
            ),
            arrayOf(
                "'sedia' and 'sediamoci'",
                "Su, forza, toglietevi i soprabiti, prendete una sedia e sediamoci attorno al camino, " +
                    "esortò battendo le mani.",
                listOf("sedia", "sediamoci"),
            ),
            arrayOf(
                "'aveva' and 'l'aveva'",
                "Lo aveva detto, e poi l'aveva rifatto.",
                listOf("aveva"),
            ),
            arrayOf(
                "two close 'sarebbe'",
                "Sarebbe bello, disse, e sarebbe anche giusto.",
                listOf("sarebbe"),
            ),
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = CASES

        /** The author's configuration file, as Kotlin. */
        val PARAMS = AnalyzerParams(
            minWordLength = 3,
            windowSize = 150,
            wordWindowSize = listOf(
                "abbia" to 10, "abbiamo" to 10, "abbiano" to 10, "avere" to 10, "avess[ei]" to 10,
                "avessero" to 10, "avete" to 10, "avev[ao]" to 10, "avevano" to 10, "avrai" to 10,
                "avranno" to 10, "avrebbe" to 10, "avrebbero" to 10, "avrei" to 10, "avrà" to 10,
                "avrò" to 10, "ebbe" to 10, "ebbero" to 50, "erano" to 50, "essendo" to 10,
                "essere" to 10, "fare" to 50, "fosse" to 10, "fossero" to 10, "fossi" to 10,
                "furono" to 10, "hanno" to 10, "ma" to 50, "po'" to 50, "quegl.*" to 50,
                "quel.*" to 50, "quest." to 50, "sarai" to 10, "saranno" to 10, "sarebbe" to 10,
                "sarebbero" to 10, "sarei" to 10, "sarà" to 10, "sarò" to 10, "siamo" to 10,
                "siano" to 10, "siete" to 10, "sono" to 10, "stat[aeio]" to 30, "stess." to 50,
            ),
            minCommonPrefix = 0,
            useStemmer = false,
            ignoredCommands = setOf(
                "afterpagetopillustration", "alternate", "ambient", "beat", "comment", "ellipsis",
                "footnote", "note", "scene", "sfx", "suppressed", "temporaljump",
            ),
            ignoredWords = setOf(
                "agli", "all[aeo]", "dagli", "dall[aeo]", "degli", "dell[aeo]", "negli", "nell[aeo]",
                "sugli", "sull[aeo]", "all", "dall", "dell", "nell", "sull", "miei", "suoi", "tuoi",
                "coi", "col", "con", "dai", "dei", "del", "fra", "gli", "nei", "nel", "per", "sui",
                "sul", "tra", "che", "chi", "non", "[st]uo", "lei", "lui", "mie", "mio", "noi", "sua",
                "sue", "tue", "voi", "ben", "giù", "mai", "pur", "qua", "qui", "era", "ero", "fui",
                "sei", "sia", "son", "hai", "fai", "fan", "sta", "sto", "vai", "[cds]al", "[cdns]el",
                "dal", "una", "uno",
            ),
            textArgument = mapOf("chapterwithsummary" to 3),
            wordFamilies = SampleFamilies.families,
        )
    }

    @Test
    fun `every occurrence is reported as an echo`() {
        val echoes = RepetitionAnalyzer.analyze(text, PARAMS)
        val marked = echoes.map { it.startOffset }.toSet()
        for (word in words) {
            val occurrences = Regex("(?iU)\\b${Regex.escape(word)}\\b").findAll(text).map { it.range.first }.toList()
            assertTrue("'$word' does not occur in the text", occurrences.isNotEmpty())
            val missed = occurrences.filterNot { it in marked }
            assertTrue(
                "'$word' at $missed is not reported; echoes found: ${echoes.map { "${it.word}@${it.startOffset}" }}",
                missed.isEmpty(),
            )
        }
    }
}
