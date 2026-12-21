package name.fabius10scudi.ideaecho

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Paths under the home directory, written with a leading `~`.
 *
 * A stored path that begins with the home is kept as `~/…`, so that it does not depend on
 * where the home really is, and the settings stay valid on another machine, or after the
 * home moves. Only `~` and `~/…` are understood, not `~user`.
 *
 * The file chooser hands back paths with their links resolved: `/Volumes/Disk/Books/x.txt`
 * for `~/Books/x.txt` when `~/Books` is a link to `/Volumes/Disk/Books`. Such a path is
 * brought back under the home through the links that can be found cheaply: the home itself,
 * the links directly in the home, and those along a hint, the path that was there before.
 */
object HomePaths {

    private const val TILDE = "~"

    private fun userHome(): Path = Paths.get(System.getProperty("user.home"))

    /**
     * [text] with the home replaced by `~`, when it is under the home as it is written, or
     * reaches the home through one of the links that [collapse] knows: see [HomePaths].
     * [hints] are earlier paths (with or without `~`) whose links are tried too.
     * Any other text is returned as it is.
     */
    fun collapse(text: String, home: Path = userHome(), hints: List<String> = emptyList()): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        val path = absolute(trimmed, home) ?: return trimmed
        val writtenHome = home.toAbsolutePath().normalize()
        // Already under the home as the user sees it: nothing to resolve.
        if (path.startsWith(writtenHome)) return withTilde(writtenHome.relativize(path))
        // Otherwise the deepest link whose target holds the path wins.
        val alias = aliases(writtenHome, hints)
            .filter { (target, _) -> path.startsWith(target) }
            .maxByOrNull { (target, _) -> target.nameCount }
            ?: return trimmed
        val (target, underHome) = alias
        return withTilde(underHome.resolve(target.relativize(path)))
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

    /** [text] as an absolute, normalized path, `~` expanded; null when it is not one. */
    private fun absolute(text: String, home: Path): Path? =
        runCatching { Paths.get(expand(text, home)) }.getOrNull()?.takeIf { it.isAbsolute }?.normalize()

    /** `~`, or `~/` followed by [rest], a path relative to the home. */
    private fun withTilde(rest: Path): String =
        if (rest.toString().isEmpty()) TILDE else TILDE + "/" + rest.joinToString("/")

    /**
     * Pairs of (where a link really leads, the same place as a path relative to [home]):
     * the home itself, each link directly in the home, and every folder in the home along
     * the [hints] whose real place differs from its written one.
     */
    private fun aliases(home: Path, hints: List<String>): List<Pair<Path, Path>> {
        val result = mutableListOf<Pair<Path, Path>>()
        fun add(underHome: Path) {
            val written = home.resolve(underHome).normalize()
            val real = runCatching { written.toRealPath() }.getOrNull() ?: return
            if (real != written) result += real to home.relativize(written)
        }
        add(Paths.get(""))
        runCatching {
            Files.list(home).use { entries ->
                entries.filter { Files.isSymbolicLink(it) }.forEach { add(home.relativize(it)) }
            }
        }
        for (hint in hints) {
            val hinted = absolute(hint.trim(), home)?.takeIf { it.startsWith(home) } ?: continue
            var folder: Path? = hinted
            while (folder != null && folder.startsWith(home) && folder != home) {
                add(home.relativize(folder))
                folder = folder.parent
            }
        }
        return result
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
