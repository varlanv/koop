package com.varlanv.koop.wire

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

class KoopDirs(val home: Path) {
    val socket: Path get() = home.resolve("daemon.sock")
    val lockFile: Path get() = home.resolve("daemon.lock")
    val pidFile: Path get() = home.resolve("daemon.pid")
    val spawnLock: Path get() = home.resolve("spawn.lock")
    val daemonLog: Path get() = home.resolve("daemon.log")

    companion object {
        const val HOME_PROPERTY = "koop.home"
        private const val HOME_DIR = ".koop"
        private const val OWNER_ONLY = "rwx------"
        private const val POSIX_VIEW = "posix"

        fun resolve(): KoopDirs {
            val installed = System.getProperty(HOME_PROPERTY)
            val home = if (installed == null) {
                Path.of(System.getProperty("user.home")).resolve(HOME_DIR)
            } else {
                Path.of(installed)
            }
            if (!Files.isDirectory(home)) {
                Files.createDirectories(home)
                if (FileSystems.getDefault().supportedFileAttributeViews().contains(POSIX_VIEW)) {
                    Files.setPosixFilePermissions(home, PosixFilePermissions.fromString(OWNER_ONLY))
                }
            }
            return KoopDirs(home)
        }
    }
}
