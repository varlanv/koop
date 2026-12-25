package com.varlanv.koop.host

import java.nio.file.Path

/** The Java installation that runs this process. */
object JavaBinary {
    private const val BIN_DIR = "bin"

    val home: Path = Path.of(System.getProperty("java.home"))

    val console: Path =
        home.resolve(BIN_DIR).resolve(
            when (HostOs.current) {
                HostOs.LINUX, HostOs.MAC -> "java"
                HostOs.WINDOWS -> "java.exe"
            },
        )

    val background: Path =
        home.resolve(BIN_DIR).resolve(
            when (HostOs.current) {
                HostOs.LINUX, HostOs.MAC -> "java"
                HostOs.WINDOWS -> "javaw.exe"
            },
        )
}
