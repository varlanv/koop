package com.varlanv.koop.engine

import com.varlanv.koop.host.PosixFiles
import java.io.BufferedOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.zip.Deflater

/** Writes ready to ship directories of apps. */
class DistWriter {
    /** Writes the directory of [app] for the workspace at [root] and returns it, or null when it cannot be replaced. */
    fun write(root: Path, app: AppBuild, mainClass: String, jvmFlags: List<String>): Path? {
        val distRoot = root.resolve(BUILD_DIR).resolve(DIST_DIR)
        val dist = distRoot.resolve(app.name)
        val staging = distRoot.resolve(app.name + STAGING_SUFFIX)
        val previous = distRoot.resolve(app.name + PREVIOUS_SUFFIX)
        FileTrees.deleteRecursively(staging)
        FileTrees.deleteRecursively(previous)
        val lib = staging.resolve(LIB_DIR)
        val bin = staging.resolve(BIN_DIR)
        Files.createDirectories(lib)
        Files.createDirectories(bin)

        val jarNames = ArrayList<String>()
        val appJar = app.name + JAR_SUFFIX
        writeJar(lib.resolve(appJar), app.classDirs)
        jarNames.add(appJar)
        for (jar in app.jars) {
            val name = jar.fileName.toString()
            Files.copy(jar, lib.resolve(name))
            jarNames.add(name)
        }

        val flags = jvmFlags.joinToString("") { flag -> " $flag" }
        writeUnixLauncher(file = bin.resolve(app.name), flags = flags, jarNames = jarNames, mainClass = mainClass)
        writeWindowsLauncher(
            file = bin.resolve(app.name + WINDOWS_LAUNCHER_SUFFIX),
            flags = flags,
            jarNames = jarNames,
            mainClass = mainClass,
        )

        try {
            if (Files.exists(dist)) {
                Files.move(dist, previous, StandardCopyOption.ATOMIC_MOVE)
            }
            Files.move(staging, dist, StandardCopyOption.ATOMIC_MOVE)
            FileTrees.deleteRecursively(previous)
        } catch (e: IOException) {
            return null
        }
        return dist
    }

    private fun writeUnixLauncher(file: Path, flags: String, jarNames: List<String>, mainClass: String) {
        val classpath = jarNames.joinToString(":") { name -> "\$DIR/$LIB_DIR/$name" }
        val script = StringBuilder()
        script.append(UNIX_SCRIPT_START).append(flags)
        script.append(" -cp \"").append(classpath).append("\" ").append(mainClass).append(" \"\$@\"\n")
        Files.writeString(file, script)
        if (PosixFiles.isSupported) {
            Files.setPosixFilePermissions(file, PosixFiles.executable)
        }
    }

    private fun writeWindowsLauncher(file: Path, flags: String, jarNames: List<String>, mainClass: String) {
        val classpath = jarNames.joinToString(";") { name -> "%DIR%\\$LIB_DIR\\$name" }
        val script = StringBuilder()
        script.append(WINDOWS_SCRIPT_START).append(flags)
        script.append(" -cp \"").append(classpath).append("\" ").append(mainClass).append(" %*\r\n")
        script.append("exit /b %ERRORLEVEL%\r\n")
        Files.writeString(file, script)
    }

    private fun writeJar(jar: Path, classDirs: List<Path>) {
        JarOutputStream(BufferedOutputStream(Files.newOutputStream(jar))).use { output ->
            output.setLevel(Deflater.BEST_SPEED)
            val seen = HashSet<String>()
            for (classDir in classDirs) {
                for (file in FileTrees.listFiles(classDir, "")) {
                    val name = FileTrees.relativeName(classDir, file)
                    if (!seen.add(name)) {
                        continue
                    }
                    val entry = JarEntry(name)
                    entry.time = ENTRY_TIME_MILLIS
                    output.putNextEntry(entry)
                    Files.copy(file, output)
                    output.closeEntry()
                }
            }
        }
    }

    companion object {
        private const val BUILD_DIR = "build"
        private const val DIST_DIR = "dist"
        private const val LIB_DIR = "lib"
        private const val BIN_DIR = "bin"
        private const val JAR_SUFFIX = ".jar"
        private const val WINDOWS_LAUNCHER_SUFFIX = ".bat"
        private const val STAGING_SUFFIX = ".staging"
        private const val PREVIOUS_SUFFIX = ".previous"
        private const val ENTRY_TIME_MILLIS = 315_532_800_000L
        private const val UNIX_SCRIPT_START = "#!/bin/sh\n" +
            "DIR=\$(CDPATH= cd -- \"\$(dirname -- \"\$0\")/..\" && pwd)\n" +
            "exec \"\${KOOP_JDK:+\$KOOP_JDK/bin/}java\""
        private const val WINDOWS_SCRIPT_START = "@echo off\r\n" +
            "setlocal\r\n" +
            "set \"DIR=%~dp0..\"\r\n" +
            "set \"JAVA=java.exe\"\r\n" +
            "if defined KOOP_JDK set \"JAVA=%KOOP_JDK%\\bin\\java.exe\"\r\n" +
            "\"%JAVA%\""
    }
}
