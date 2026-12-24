package com.varlanv.koop.host

import java.nio.file.Path

object JavaBinary {
    private const val BIN_DIR = "bin"

    fun console(javaHome: Path): Path {
        val name = when (HostOs.current) {
            HostOs.LINUX, HostOs.MAC -> "java"
            HostOs.WINDOWS -> "java.exe"
        }
        return javaHome.resolve(BIN_DIR).resolve(name)
    }

    fun background(javaHome: Path): Path {
        val name = when (HostOs.current) {
            HostOs.LINUX, HostOs.MAC -> "java"
            HostOs.WINDOWS -> "javaw.exe"
        }
        return javaHome.resolve(BIN_DIR).resolve(name)
    }
}
