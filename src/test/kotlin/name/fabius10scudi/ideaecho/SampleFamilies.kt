package name.fabius10scudi.ideaecho

/** The word families file in the test resources, loaded once. */
object SampleFamilies {
    val families: WordFamilies by lazy {
        val stream = SampleFamilies::class.java.getResourceAsStream("word-families-sample.txt")
            ?: error("word-families-sample.txt not found in the test resources")
        stream.use { WordFamilies.read(it) }
    }
}
