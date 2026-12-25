package com.varlanv.koop

import java.nio.file.Files
import java.nio.file.Path

/** Locates the root of a workspace or project. */
object WorkspaceRoot {
    val clientDir: Path = Path.of("").toAbsolutePath()

    /**
     * Returns the closest directory, from [start] upwards, that is marked by the [marker] file, or null when there is
     * none.
     */
    fun find(start: Path, marker: String = Commands.ROOT_FILE): Path? {
        var dir: Path? = start
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve(marker))) {
                return dir.toRealPath()
            }
            dir = dir.parent
        }
        return null
    }
}
