package com.varlanv.koop.engine

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Hashes files and remembers the hashes, so one instance is meant to be kept between builds. */
class SourceIndex {
    private val entries = ConcurrentHashMap<Path, SourceEntry>()

    /** Adds the sources in [sourceRoots], named relative to [root], to [key] and returns how many there are. */
    fun addSources(key: KeyBuilder, root: Path, sourceRoots: List<Path>): Int {
        var count = 0
        for (sourceRoot in sourceRoots) {
            for (file in FileTrees.listFiles(sourceRoot, SOURCE_SUFFIX)) {
                key.add(FileTrees.relativeName(root, file))
                key.add(hashOf(file))
                count++
            }
        }
        return count
    }

    /** Returns a hash of the content of [file], reusing an earlier one when the file looks unchanged. */
    fun hashOf(file: Path): String {
        val attributes = Files.readAttributes(file, BasicFileAttributes::class.java)
        val modifiedNanos = attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS)
        val size = attributes.size()
        val known = entries[file]
        if (known != null && known.modifiedNanos == modifiedNanos && known.size == size) {
            return known.hash
        }
        val hash = FileTrees.hashFile(file)
        entries[file] = SourceEntry(modifiedNanos = modifiedNanos, size = size, hash = hash)
        return hash
    }

    companion object {
        private const val SOURCE_SUFFIX = ".kt"
    }
}
