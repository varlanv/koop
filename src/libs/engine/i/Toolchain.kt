package com.varlanv.koop.engine

import java.io.File
import java.nio.file.Path
import org.jetbrains.kotlin.config.KotlinCompilerVersion

/** The parts of the Kotlin toolchain that a build uses. */
class Toolchain(val stdlib: Path) {
    companion object {
        private const val STDLIB_PREFIX = "kotlin-stdlib-"

        val kotlinVersion: String = KotlinCompilerVersion.VERSION
        val jdkVersion: String = Runtime.version().toString()
        val current: Toolchain? = fromClasspath()

        private fun fromClasspath(): Toolchain? {
            for (entry in System.getProperty("java.class.path").split(File.pathSeparator)) {
                val path = Path.of(entry)
                if (path.fileName.toString().startsWith(STDLIB_PREFIX)) {
                    return Toolchain(path.toAbsolutePath())
                }
            }
            return null
        }
    }
}
