package name.fabius10scudi.ideaecho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** The families file of the tests, and a small lexicon in the Morph-it! format for their forms. */
private object FamiliesFixture {
    val families: WordFamilies get() = SampleFamilies.families

    val lexicon: MorphLexicon by lazy {
        val entries = """
            sedia	sedia	NOUN-F:s
            sedere	sedere	VER:inf+pres
            siede	sedere	VER:ind+pres+3+s
            seduto	sedere	VER:part+past+s+m
            archi	arco	NOUN-M:p
            arcate	arcata	NOUN-F:p
            danzanti	danzare	VER:part+pres+p
            danze	danza	NOUN-F:p
            ragazzine	ragazzina	NOUN-F:p
            ragazze	ragazza	NOUN-F:p
            manca	mancare	VER:ind+pres+3+s
            vado	andare	VER:ind+pres+1+s
            andare	andare	VER:inf+pres
            san	sapere	VER:ind+pres+3+p
            sanno	sapere	VER:ind+pres+3+p
            sapeva	sapere	VER:impf+3+s
        """.trimIndent()
        MorphLexicon.read(entries.byteInputStream())
    }

    /** Only the families and the lexicon group words: no stemmer, no common prefix. */
    fun params(lexicon: MorphLexicon? = this.lexicon) = AnalyzerParams(
        minWordLength = 2,
        windowSize = 160,
        ignoredWords = emptySet(),
        ignoredCommands = emptySet(),
        textArgument = emptyMap(),
        minCommonPrefix = 0,
        useStemmer = false,
        lexicon = lexicon,
        wordFamilies = families,
    )
}

/** Pairs that a family of the file makes echoes of each other, in a short sentence. */
@RunWith(Parameterized::class)
class WordFamiliesTest(private val first: String, private val second: String) {

    companion object {
        private val PAIRS = listOf(
            "archi/arcate",          // forms of two entries, through the lexicon
            "città/cittadino",
            "danzanti/danze",
            "eremo/eremita",
            "manca/mancanza",
            "mattino/mattinata",
            "ragazzine/ragazze",     // the file writes them in capitals
            "sala/saletta",
            "saletta/salone",        // any two entries of a family
            "sedia/seduto",
            "sedia/siede",
            "vado/andatura",
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}/{1}")
        fun pairs(): List<Array<String>> = PAIRS.map { it.split('/').toTypedArray() }
    }

    @Test
    fun `nearby words of one family are reported as echoes`() {
        val text = "Prima $first e poi $second."
        val firstOffset = text.indexOf(first)
        val secondOffset = text.indexOf(second, firstOffset + first.length)
        val echoes = RepetitionAnalyzer.analyze(text, FamiliesFixture.params())
        val marked = echoes.map { it.startOffset }.toSet()
        assertTrue(
            "'$first' and '$second' should be echoes; echoes found: ${echoes.map { it.word }}",
            firstOffset in marked && secondOffset in marked,
        )
    }
}

/** What the families do not relate, and how the file is read. */
class WordFamiliesRulesTest {

    private val families get() = FamiliesFixture.families
    private val lexicon get() = FamiliesFixture.lexicon

    @Test
    fun `comments and blank lines are skipped`() {
        // sedia, sala, mattino, danza, eremo, arco, ragazza, mancare, andare, città, vedere,
        // scendere; the exclusion is not a family.
        assertEquals(12, families.size)
        assertEquals(1, families.exclusions)
        assertEquals(emptyList<WordFamilies.LineProblem>(), families.problems)
    }

    /** The problems that reading [text] gives. */
    private fun problemsOf(text: String): List<WordFamilies.LineProblem> =
        WordFamilies.read(text.byteInputStream()).problems

    @Test
    fun `a family of a single word is reported with its line, and the other lines are used`() {
        val f = WordFamilies.read("# families\n\nsala saletta\nsolitario   # alone\nmattino mattinata\n".byteInputStream())
        assertEquals(
            listOf(WordFamilies.LineProblem(4, "solitario   # alone", WordFamilies.Problem.SINGLE_WORD)),
            f.problems,
        )
        assertEquals(2, f.size)
        assertTrue(f.related("sala", "saletta", null))
        assertTrue(f.related("mattino", "mattinata", null))
        // The same word twice is still one word.
        assertEquals(WordFamilies.Problem.SINGLE_WORD, problemsOf("sala Sala\n").single().problem)
    }

    @Test
    fun `an exclusion keeps apart what the lexicon relates`() {
        val withFamilies = FamiliesFixture.params()
        val without = withFamilies.copy(wordFamilies = null)
        // 'san' is a form of 'sapere' in the lexicon, and begins like 'sapeva' and 'sanno'.
        assertTrue(RepetitionAnalyzer.wordsMatch("san", "sapeva", without))
        assertFalse(RepetitionAnalyzer.wordsMatch("san", "sapeva", withFamilies))
        assertFalse(RepetitionAnalyzer.wordsMatch("sanno", "san", withFamilies))
        // The other forms of sapere are untouched, and 'san' is still an echo of itself.
        assertTrue(RepetitionAnalyzer.wordsMatch("sanno", "sapeva", withFamilies))
        assertTrue(RepetitionAnalyzer.wordsMatch("san", "san", withFamilies))
    }

    @Test
    fun `san is no echo of sapere in the text`() {
        val echoes = RepetitionAnalyzer.analyze("Davanti a San Pietro non sapeva che dire.", FamiliesFixture.params())
        assertEquals(emptyList<String>(), echoes.map { it.word })
    }

    @Test
    fun `an exclusion wins over a family`() {
        val f = WordFamilies.read("sala saletta\nsala ! saletta\n".byteInputStream())
        assertTrue(f.related("sala", "saletta", null))
        assertTrue(f.excluded("saletta", "sala", null))
        val params = FamiliesFixture.params(lexicon = null).copy(wordFamilies = f)
        assertFalse(RepetitionAnalyzer.wordsMatch("sala", "saletta", params))
    }

    @Test
    fun `malformed exclusions are reported with their lines, and the other lines are used`() {
        val f = WordFamilies.read("! sapere\nsan !\n!\na ! b ! c\nsan ! sapere\n".byteInputStream())
        assertEquals(
            listOf(
                WordFamilies.Problem.EMPTY_SIDE to 1,
                WordFamilies.Problem.EMPTY_SIDE to 2,
                WordFamilies.Problem.EMPTY_SIDE to 3,
                WordFamilies.Problem.SEVERAL_EXCLUSIONS to 4,
            ),
            f.problems.map { it.problem to it.lineNumber },
        )
        assertEquals(1, f.exclusions)
        assertTrue(f.excluded("san", "sapere", null))
        // A '!' in a comment is not an exclusion.
        assertEquals(0, WordFamilies.read("sala saletta  # not an exclusion!\n".byteInputStream()).exclusions)
    }

    @Test
    fun `words of different families are not related`() {
        assertFalse(families.related("sedia", "sala", lexicon))
        assertFalse(families.related("saletta", "mattinata", lexicon))
    }

    @Test
    fun `words outside the file are not related`() {
        assertFalse(families.related("solitario", "solitudine", lexicon))
        assertFalse(families.related("casa", "sedia", lexicon))
    }

    @Test
    fun `forms of one entry are left to the lexicon rule`() {
        // Both are 'andare': the family does not relate them, and the lexicon rule keeps
        // apart forms that begin differently.
        assertFalse(families.related("vado", "andare", lexicon))
        assertFalse(RepetitionAnalyzer.wordsMatch("vado", "andare", FamiliesFixture.params()))
    }

    @Test
    fun `without the lexicon only the written words count`() {
        assertTrue(families.related("arco", "arcata", null))
        assertFalse(families.related("archi", "arcate", null))
        assertFalse(RepetitionAnalyzer.wordsMatch("archi", "arcate", FamiliesFixture.params(lexicon = null)))
    }

    @Test
    fun `case, decomposed accents and apostrophes do not count`() {
        assertTrue(families.related("RAGAZZA", "ragazzina", null))
        assertTrue(families.related("citta\u0300", "cittadino", null))
        val elided = WordFamilies.read("po' pochino\n".byteInputStream())
        assertTrue(elided.related("po", "pochino", null))
    }

    @Test
    fun `without families nothing changes`() {
        val params = FamiliesFixture.params().copy(wordFamilies = null)
        assertFalse(RepetitionAnalyzer.wordsMatch("sedia", "siede", params))
    }
}
