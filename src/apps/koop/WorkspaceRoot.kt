package com.varlanv.koop

import java.nio.file.Files
import java.nio.file.Path

object WorkspaceRoot {
    fun find(start: Path): Path? {
        var dir: Path? = start
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve(Commands.ROOT_FILE))) {
                return dir.toRealPath()
            }
            dir = dir.parent
        }
        return null
    }
}
