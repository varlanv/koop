package koop.engine

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/** Helpers for files and directory trees. */
object FileTrees {
    private const val NAME_SEPARATOR = '/'

    /** Deletes [dir] with everything in it; does nothing when it does not exist. */
    fun deleteRecursively(dir: Path) {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return
        }
        Files.walk(dir).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { path -> Files.delete(path) }
        }
    }

    /** Returns the files at any depth in [dir] that end with [suffix], sorted; empty when [dir] is not a directory. */
    fun listFiles(dir: Path, suffix: String): List<Path> {
        if (!Files.isDirectory(dir)) {
            return emptyList()
        }
        return Files.walk(dir).use { paths ->
            paths.filter { path -> path.toString().endsWith(suffix) && Files.isRegularFile(path) }.sorted().toList()
        }
    }

    /** Returns the directories directly in [dir], sorted; empty when [dir] is not a directory. */
    fun listDirs(dir: Path): List<Path> {
        if (!Files.isDirectory(dir)) {
            return emptyList()
        }
        return Files.list(dir).use { paths ->
            paths.filter { path -> Files.isDirectory(path) }.sorted().toList()
        }
    }

    /** Returns the path of [file] relative to [base], written the same way on every OS. */
    fun relativeName(base: Path, file: Path): String = slashed(base.relativize(file))

    /** Returns [path] written with `/` between its names on every OS. */
    fun slashed(path: Path): String = path.toString().replace(File.separatorChar, NAME_SEPARATOR)

    /** Returns a hash of the content of [file]. */
    fun hashFile(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Files.readAllBytes(file))
        return HexFormat.of().formatHex(digest.digest())
    }
}
