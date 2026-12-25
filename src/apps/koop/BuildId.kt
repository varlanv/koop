package com.varlanv.koop

import java.io.File

/** Identifies the koop build that this process runs. */
object BuildId {
    val classpath: List<String> =
        System.getProperty("java.class.path").split(File.pathSeparator).map { entry -> File(entry).absolutePath }

    /** Returns a text that tells this build apart from other builds of koop. */
    fun current(): String {
        val id = StringBuilder()
        for (entry in classpath) {
            val file = File(entry)
            id.append(entry).append(':').append(file.length()).append(':').append(file.lastModified()).append(';')
        }
        return id.toString()
    }
}
