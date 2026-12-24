package com.varlanv.koop.engine

import java.nio.file.Path

interface Engine {
    fun build(root: Path, mode: BuildMode, console: Console): BuildOutcome

    fun launchCommand(app: AppBuild, mainClass: String, mode: BuildMode): List<String>

    fun dist(root: Path, app: AppBuild, mainClass: String, mode: BuildMode): Path?
}
