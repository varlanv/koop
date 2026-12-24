package com.varlanv.koop.engine

import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler

class KotlinCompiler(private val toolchain: Toolchain) {
    fun flags(mode: BuildMode): List<String> {
        val flags = ArrayList<String>(COMMON_FLAGS)
        if (mode == BuildMode.DEBUG) {
            flags.add("-Xassertions=always-enable")
        } else {
            flags.add("-Xassertions=always-disable")
            flags.add("-Xno-param-assertions")
            flags.add("-Xno-receiver-assertions")
        }
        return flags
    }

    fun compile(
        moduleName: String,
        mode: BuildMode,
        sourceRoots: List<Path>,
        classpath: List<Path>,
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
        args.add(toolchain.javaHome.toString())
        args.add("-cp")
        args.add((listOf(toolchain.stdlib) + classpath).joinToString(File.pathSeparator))
        args.addAll(flags(mode))
        for (sourceRoot in sourceRoots) {
            args.add(sourceRoot.toString())
        }
        return try {
            K2JVMCompiler().exec(messages, *args.toTypedArray()) == ExitCode.OK
        } catch (e: Throwable) {
            e.printStackTrace(messages)
            false
        }
    }

    companion object {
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
    }
}
