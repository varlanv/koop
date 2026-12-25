package com.varlanv.koop.engine

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Store of compiled units. Creating it deletes the content of [stagingDir], so that directory must not be shared. */
class UnitCache(private val unitsDir: Path, private val stagingDir: Path) {
    init {
        FileTrees.deleteRecursively(stagingDir)
        Files.createDirectories(stagingDir)
        Files.createDirectories(unitsDir)
    }

    /** Returns the unit stored under [key], or null when there is none. */
    fun lookup(key: String): UnitResult? {
        val dir = unitsDir.resolve(key)
        val meta = dir.resolve(META_FILE)
        if (!Files.isRegularFile(meta)) {
            return null
        }
        var outputHash = ""
        var usesVector = false
        val mainClasses = ArrayList<String>()
        for (line in Files.readAllLines(meta)) {
            val separator = line.indexOf(' ')
            if (separator < 0) {
                continue
            }
            val name = line.substring(0, separator)
            val value = line.substring(separator + 1)
            when (name) {
                META_HASH -> outputHash = value
                META_VECTOR -> usesVector = value == META_TRUE
                META_MAIN -> mainClasses.add(value)
            }
        }
        return UnitResult(
            classes = dir.resolve(CLASSES_DIR),
            outputHash = outputHash,
            mainClasses = mainClasses,
            usesVector = usesVector,
        )
    }

    /** Creates an empty directory to compile a unit in; pass it to [commit] or [discard]. */
    fun newStaging(): Path = Files.createTempDirectory(stagingDir, STAGING_PREFIX)

    /** Returns where the classes compiled in [staging] must be put. */
    fun classesOf(staging: Path): Path = staging.resolve(CLASSES_DIR)

    /**
     * Stores the unit compiled in [staging] under [key] and returns the stored unit, or null when that failed. Do not
     * use [staging] afterwards.
     */
    fun commit(key: String, staging: Path, findMain: Boolean): UnitResult? {
        val classes = classesOf(staging)
        Files.createDirectories(classes)
        val scan = ClassScan.scan(classes, findMain)
        val meta = StringBuilder()
        meta.append(META_HASH).append(' ').append(scan.outputHash).append('\n')
        meta.append(META_VECTOR).append(' ').append(if (scan.usesVector) META_TRUE else META_FALSE).append('\n')
        for (mainClass in scan.mainClasses) {
            meta.append(META_MAIN).append(' ').append(mainClass).append('\n')
        }
        Files.writeString(staging.resolve(META_FILE), meta)
        try {
            Files.move(staging, unitsDir.resolve(key), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            FileTrees.deleteRecursively(staging)
        }
        return lookup(key)
    }

    /** Deletes [staging] without storing anything. */
    fun discard(staging: Path) {
        FileTrees.deleteRecursively(staging)
    }

    companion object {
        private const val META_FILE = "meta"
        private const val CLASSES_DIR = "classes"
        private const val STAGING_PREFIX = "unit"
        private const val META_HASH = "hash"
        private const val META_VECTOR = "vector"
        private const val META_MAIN = "main"
        private const val META_TRUE = "1"
        private const val META_FALSE = "0"
    }
}
