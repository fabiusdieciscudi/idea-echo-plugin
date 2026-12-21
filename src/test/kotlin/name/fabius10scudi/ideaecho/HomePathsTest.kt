package name.fabius10scudi.ideaecho

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class HomePathsTest {

    private lateinit var root: Path
    private lateinit var realHome: Path
    private lateinit var linkedHome: Path

    @Before
    fun setUp() {
        root = Files.createTempDirectory("home-paths").toRealPath()
        realHome = Files.createDirectories(root.resolve("Volumes/Disk/Name"))
        Files.createDirectories(root.resolve("Users"))
        // The home as the system names it, a link to where it really is.
        linkedHome = Files.createSymbolicLink(root.resolve("Users/name"), realHome)
    }

    @After
    fun tearDown() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `a path under the home gets a tilde`() {
        assertEquals("~/Dati/lexicon.txt", HomePaths.collapse("$realHome/Dati/lexicon.txt", realHome))
        assertEquals("~", HomePaths.collapse(realHome.toString(), realHome))
    }

    @Test
    fun `a path under the resolved home gets a tilde too`() {
        // The file chooser may hand back the home with its link resolved.
        assertEquals("~/Dati/lexicon.txt", HomePaths.collapse("$realHome/Dati/lexicon.txt", linkedHome))
        assertEquals("~/Dati/lexicon.txt", HomePaths.collapse("$linkedHome/Dati/lexicon.txt", linkedHome))
    }

    @Test
    fun `other paths are left as they are`() {
        assertEquals("/opt/data/lexicon.txt", HomePaths.collapse("/opt/data/lexicon.txt", realHome))
        // Same leading letters, but not inside the home.
        assertEquals("$realHome-old/x.txt", HomePaths.collapse("$realHome-old/x.txt", realHome))
        assertEquals("relative/x.txt", HomePaths.collapse("relative/x.txt", realHome))
        assertEquals("", HomePaths.collapse("  ", realHome))
    }

    @Test
    fun `a path with a tilde stays as it is`() {
        assertEquals("~/Dati/lexicon.txt", HomePaths.collapse(" ~/Dati/lexicon.txt ", linkedHome))
    }

    @Test
    fun `the tilde is expanded to the home`() {
        assertEquals("$linkedHome/Dati/lexicon.txt", HomePaths.expand("~/Dati/lexicon.txt", linkedHome))
        assertEquals(linkedHome.toString(), HomePaths.expand("~", linkedHome))
        assertEquals("/opt/x.txt", HomePaths.expand("/opt/x.txt", linkedHome))
        // Only the current user's home is understood.
        assertEquals("~other/x.txt", HomePaths.expand("~other/x.txt", linkedHome))
    }
}
