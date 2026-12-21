package name.fabius10scudi.ideaecho

import java.nio.file.Files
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
        for (base in forms(home)) {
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

    /**
     * True when [path] is [base] or inside it, comparing them as written and with their
     * links resolved: `~/Books/x.yaml` is inside `/Volumes/Disk/Name/Books` when the home
     * is a link to `/Volumes/Disk/Name`. [path] need not exist yet.
     */
    fun isInside(path: Path, base: Path): Boolean {
        val bases = forms(base)
        return forms(path).any { p -> bases.any { b -> p.startsWith(b) } }
    }

    /** [path] absolute and normalized, and, when different, with the links of its existing part resolved. */
    private fun forms(path: Path): List<Path> {
        val written = path.toAbsolutePath().normalize()
        val real = realPath(written)
        return listOfNotNull(written, real?.takeIf { it != written })
    }

    /** [path] with links resolved, for a path whose last parts may not exist yet. */
    private fun realPath(path: Path): Path? {
        var existing: Path? = path
        while (existing != null && !Files.exists(existing)) existing = existing.parent
        if (existing == null) return null
        val real = runCatching { existing.toRealPath() }.getOrNull() ?: return null
        return real.resolve(existing.relativize(path)).normalize()
    }
}
