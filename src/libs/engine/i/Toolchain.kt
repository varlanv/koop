package com.varlanv.koop.engine

import com.varlanv.koop.host.JavaBinary
import java.io.File
import java.nio.file.Path
import org.jetbrains.kotlin.config.KotlinCompilerVersion

class Toolchain(val stdlib: Path, val javaHome: Path, val kotlinVersion: String, val jdkVersion: String) {
    val java: Path get() = JavaBinary.console(javaHome)

    companion object {
        private const val STDLIB_PREFIX = "kotlin-stdlib-"

        fun fromClasspath(): Toolchain? {
            for (entry in System.getProperty("java.class.path").split(File.pathSeparator)) {
                val path = Path.of(entry)
                if (path.fileName.toString().startsWith(STDLIB_PREFIX)) {
                    return Toolchain(
                        stdlib = path.toAbsolutePath(),
                        javaHome = Path.of(System.getProperty("java.home")),
                        kotlinVersion = KotlinCompilerVersion.VERSION,
                        jdkVersion = Runtime.version().toString(),
                    )
                }
            }
            return null
        }
    }
}
