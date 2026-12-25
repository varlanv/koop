package koop.engine

import java.nio.file.Path

/** Builds the apps of a workspace and prepares them to run or ship. */
interface Engine {
    /**
     * Compiles the workspace at [root] and blocks until done; compile errors and mistakes in `build.kts` make the
     * outcome not ok instead of throwing.
     */
    fun build(root: Path, mode: BuildMode, console: Console): BuildOutcome

    /** Returns the command that starts [app], ready for its arguments to be appended; nothing is started. */
    fun launchCommand(app: AppBuild, mainClass: String, mode: BuildMode): List<String>

    /** Writes [app] as a ready to ship directory and returns it, or null when that directory cannot be replaced. */
    fun dist(root: Path, app: AppBuild, mainClass: String, mode: BuildMode): Path?
}
