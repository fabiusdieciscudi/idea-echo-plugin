package name.fabius10scudi.ideaecho

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Word pairs that should be reported as echoes of each other when they appear close together.
 *
 * Each case puts the two words in a single short sentence and checks that both occurrences are
 * marked. The filters are neutral (no ignored words, no ignored commands, minimum length 2), so a
 * failure here means the grouping itself misses the pair, not a filter configured by the user.
 * Grouping uses the default common prefix, a small lexicon in the Morph-it! format, which
 * stands in for the real file the user downloads, and a small word families file, which
 * stands in for the user's own: some pairs (`sala` / `saletta`) are related by it alone.
 *
 * A single word (no slash) checks that an identical repetition is detected. A form with an
 * elision (`l'aveva`) is checked on the word after the apostrophe, where the analyzer marks it.
 */
@RunWith(Parameterized::class)
class RepetitionAnalyzerTest(private val first: String, private val second: String) {

    companion object {
        private val PAIRS = listOf(
            "acqua/acquatica",
            "altre/altro",
            "andare/andrà",
            "archi/arcate",
            "aveva/l'aveva",
            "bella/bellezza",
            "costruita/costruzione",
            "danzanti/danze",
            "delicatamente/delicatezza",
            "divenne/divenire",
            "eremo/eremita",
            "fede/fedele",
            "gentile/gentilissimo",
            "impercettibili/impercettibilmente",
            "insistette/insistenza",
            "intervistarlo/intervista",
            "limiti/limitato",
            "manca/mancanza",
            "mattino/mattinata",
            "offriva/offerto",
            "origine/originale",
            "particolare/particolari",
            "pochi/poco",
            "poco/pochi",
            "procediamo/procedettero",
            "professione/professionista",
            "qualcosa",
            "quiete/quieto",
            "ragazzine/ragazze",
            "raggiunsero/raggiungere",
            "respiro/respirazione",
            "riproduzione/riprodurre",
            "sala/saletta",
            "scendergli/sceso",
            "secolo/secolare",
            "sedia/sediamoci",
            "sfrecciò/sfreccianti",
            "stessa/stesse",
            "stringeva/strinse",
            "titolo",
            "trascorso/trascorrere",
            "unito/univa",
            "uscisse/uscito",
            "vedere/vide",
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}/{1}")
        fun pairs(): List<Array<String>> = PAIRS.map { entry ->
            val words = entry.split('/')
            arrayOf(words.first(), words.last())
        }

        private val PARAMS = AnalyzerParams(
            minWordLength = 2,
            windowSize = 160,
            ignoredWords = emptySet(),
            ignoredCommands = emptySet(),
            textArgument = emptyMap(),
            minCommonPrefix = 4,
            lexicon = SampleLexicon.lexicon,
            wordFamilies = SampleFamilies.families,
        )
    }

    /** Where the analyzer marks [written], found at [from]: after an elision (`l'aveva`), on the word. */
    private fun markedOffset(text: String, written: String, from: Int): Int {
        val start = text.indexOf(written, from)
        return start + written.lastIndexOfAny(charArrayOf('\'', '\u2019')).let { if (it < 0) 0 else it + 1 }
    }

    @Test
    fun `nearby occurrences are reported as echoes`() {
        val text = "Prima $first e poi $second."
        val firstOffset = markedOffset(text, first, 0)
        val secondOffset = markedOffset(text, second, text.indexOf(first) + first.length)

        val echoes = RepetitionAnalyzer.analyze(text, PARAMS)
        val markedOffsets = echoes.map { it.startOffset }.toSet()

        assertTrue(
            "'$first' and '$second' should be echoes; stems: '${RepetitionAnalyzer.stem(first)}' vs " +
                "'${RepetitionAnalyzer.stem(second)}'; echoes found: ${echoes.map { it.word }}",
            firstOffset in markedOffsets && secondOffset in markedOffsets,
        )
    }
}
