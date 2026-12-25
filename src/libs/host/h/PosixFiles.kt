package com.varlanv.koop.host

import java.nio.file.FileSystems
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

/** POSIX file permissions; check [isSupported] before setting them. */
object PosixFiles {
    private const val VIEW = "posix"
    private const val OWNER_ONLY = "rwx------"
    private const val EXECUTABLE = "rwxr-xr-x"

    val isSupported: Boolean = FileSystems.getDefault().supportedFileAttributeViews().contains(VIEW)
    val ownerOnly: Set<PosixFilePermission> = PosixFilePermissions.fromString(OWNER_ONLY)
    val executable: Set<PosixFilePermission> = PosixFilePermissions.fromString(EXECUTABLE)
}
