package com.varlanv.koop.wire

import com.varlanv.koop.host.PosixFiles
import java.nio.file.Files
import java.nio.file.Path

/** Where the koop home and the daemon files of one koop version are. */
class KoopDirs(val home: Path, val version: String) {
    val daemonDir: Path = home.resolve(DAEMONS_DIR).resolve(daemonName(version))
    val socket: Path = daemonDir.resolve("daemon.sock")
    val lockFile: Path = daemonDir.resolve("daemon.lock")
    val pidFile: Path = daemonDir.resolve("daemon.pid")
    val spawnLock: Path = daemonDir.resolve("spawn.lock")
    val daemonLog: Path = daemonDir.resolve("daemon.log")

    companion object {
        const val HOME_PROPERTY = "koop.home"
        const val VERSION_PROPERTY = "koop.version"
        private const val HOME_DIR = ".koop"
        private const val DAEMONS_DIR = "daemons"
        private const val LOCAL_VERSION = "local"
        private const val DAEMON_NAME_LENGTH = 12
        private val COMMIT = Regex("[0-9a-f]{40}")
        private val HOME: Path = System.getProperty(HOME_PROPERTY)?.let { installed -> Path.of(installed) }
            ?: Path.of(System.getProperty("user.home")).resolve(HOME_DIR)
        private val VERSION: String = System.getProperty(VERSION_PROPERTY) ?: LOCAL_VERSION

        /** Returns the directories of the running koop, creating them when needed. */
        fun resolve(): KoopDirs {
            if (!Files.isDirectory(HOME)) {
                Files.createDirectories(HOME)
                if (PosixFiles.isSupported) {
                    Files.setPosixFilePermissions(HOME, PosixFiles.ownerOnly)
                }
            }
            val dirs = KoopDirs(HOME, VERSION)
            Files.createDirectories(dirs.daemonDir)
            return dirs
        }

        private fun daemonName(version: String): String =
            if (COMMIT.matches(version)) version.take(DAEMON_NAME_LENGTH) else LOCAL_VERSION
    }
}
