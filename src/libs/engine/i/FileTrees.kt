package com.varlanv.koop.engine

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

object FileTrees {
    private const val NAME_SEPARATOR = '/'

    fun deleteRecursively(dir: Path) {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return
        }
        Files.walk(dir).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { path -> Files.delete(path) }
        }
    }

    fun listFiles(dir: Path, suffix: String): List<Path> {
        if (!Files.isDirectory(dir)) {
            return emptyList()
        }
        return Files.walk(dir).use { paths ->
            paths.filter { path -> path.toString().endsWith(suffix) && Files.isRegularFile(path) }.sorted().toList()
        }
    }

    fun listDirs(dir: Path): List<Path> {
        if (!Files.isDirectory(dir)) {
            return emptyList()
        }
        return Files.list(dir).use { paths ->
            paths.filter { path -> Files.isDirectory(path) }.sorted().toList()
        }
    }

    fun relativeName(base: Path, file: Path): String =
        base.relativize(file).toString().replace(File.separatorChar, NAME_SEPARATOR)

    fun hashFile(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Files.readAllBytes(file))
        return HexFormat.of().formatHex(digest.digest())
    }
}
