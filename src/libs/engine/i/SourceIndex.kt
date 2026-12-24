package com.varlanv.koop.engine

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SourceIndex {
    private val entries = ConcurrentHashMap<Path, SourceEntry>()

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
