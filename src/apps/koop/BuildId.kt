package com.varlanv.koop

import java.io.File

object BuildId {
    fun classpath(): List<String> =
        System.getProperty("java.class.path").split(File.pathSeparator).map { entry -> File(entry).absolutePath }

    fun current(): String {
        val id = StringBuilder()
        for (entry in classpath()) {
            val file = File(entry)
            id.append(entry).append(':').append(file.length()).append(':').append(file.lastModified()).append(';')
        }
        return id.toString()
    }
}
