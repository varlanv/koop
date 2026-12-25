package koop.engine

import koop.host.JavaBinary
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler

/** Compiles Kotlin sources to class files. */
class KotlinCompiler(private val toolchain: Toolchain) {
    /** Returns the compiler options that [compile] uses for [mode]. */
    fun flags(mode: BuildMode): List<String> = if (mode == BuildMode.DEBUG) DEBUG_FLAGS else FAST_FLAGS

    /**
     * Compiles [sourceRoots] into [outputDir] and returns whether it succeeded; errors go to [messages] instead of
     * being thrown. The `internal` declarations of [friendPaths], which are part of [classpath], are visible.
     */
    fun compile(
        moduleName: String,
        mode: BuildMode,
        sourceRoots: List<Path>,
        classpath: List<Path>,
        friendPaths: List<Path>,
        outputDir: Path,
        messages: PrintStream,
    ): Boolean {
        val args = ArrayList<String>()
        args.add("-d")
        args.add(outputDir.toString())
        args.add("-module-name")
        args.add(moduleName)
        args.add("-no-stdlib")
        args.add("-no-reflect")
        args.add("-jdk-home")
        args.add(JavaBinary.home.toString())
        args.add("-cp")
        args.add((listOf(toolchain.stdlib) + classpath).joinToString(File.pathSeparator))
        if (friendPaths.isNotEmpty()) {
            args.add(FRIEND_PATHS_PREFIX + friendPaths.joinToString(","))
        }
        args.addAll(flags(mode))
        for (sourceRoot in sourceRoots) {
            args.add(sourceRoot.toString())
        }
        return try {
            K2JVMCompiler().execFullPathsInMessages(messages, args.toTypedArray()) == ExitCode.OK
        } catch (e: Throwable) {
            e.printStackTrace(messages)
            false
        }
    }

    companion object {
        private const val FRIEND_PATHS_PREFIX = "-Xfriend-paths="
        private val COMMON_FLAGS = listOf(
            "-jvm-target",
            "27",
            "-progressive",
            "-Wextra",
            "-Xjsr305=strict",
            "-Xadd-modules=jdk.incubator.vector",
            "-Xreturn-value-checker=full",
            "-Xwarning-level=NOTHING_TO_INLINE:disabled",
            "-opt-in",
            "kotlin.contracts.ExperimentalContracts",
        )
        private val DEBUG_FLAGS = COMMON_FLAGS + "-Xassertions=always-enable"
        private val FAST_FLAGS = COMMON_FLAGS + listOf(
            "-Xassertions=always-disable",
            "-Xno-param-assertions",
            "-Xno-receiver-assertions",
        )
    }
}
