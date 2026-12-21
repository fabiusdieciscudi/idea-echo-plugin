package name.fabius10scudi.ideaecho

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Paths under the home directory, written with a leading `~`.
 *
 * A stored path that begins with the home is kept as `~/…`, so that it does not depend on
 * where the home really is: the file chooser may hand back the home with its links resolved
 * (`/Volumes/Disk/Name/…` for `/Users/name/…`), and the settings stay valid on another
 * machine, or after the home moves. Only `~` and `~/…` are understood, not `~user`.
 */
object HomePaths {

    private const val TILDE = "~"

    private fun userHome(): Path = Paths.get(System.getProperty("user.home"))

    /**
     * [text] with the home replaced by `~`, when it begins with the home as it is written or
     * as it is once its links are resolved; any other text is returned as it is.
     */
    fun collapse(text: String, home: Path = userHome()): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        val path = runCatching { Paths.get(expand(trimmed, home)) }.getOrNull()
            ?.takeIf { it.isAbsolute }?.normalize() ?: return trimmed
        for (base in homeForms(home)) {
            if (!path.startsWith(base)) continue
            val rest = base.relativize(path)
            return if (rest.toString().isEmpty()) TILDE else TILDE + "/" + rest.joinToString("/")
        }
        return trimmed
    }

    /** [text] with a leading `~` replaced by the home; any other text is returned as it is. */
    fun expand(text: String, home: Path = userHome()): String {
        val trimmed = text.trim()
        return when {
            trimmed == TILDE -> home.toString()
            trimmed.startsWith("$TILDE/") || trimmed.startsWith(TILDE + java.io.File.separator) ->
                home.resolve(trimmed.substring(2)).toString()
            else -> trimmed
        }
    }

    /** The home as it is written and, when different, with its links resolved. */
    private fun homeForms(home: Path): List<Path> {
        val written = home.toAbsolutePath().normalize()
        val real = runCatching { home.toRealPath() }.getOrNull()
        return listOfNotNull(written, real?.takeIf { it != written })
    }
}
