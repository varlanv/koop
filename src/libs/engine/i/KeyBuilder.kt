package com.varlanv.koop.engine

import java.security.MessageDigest
import java.util.HexFormat

class KeyBuilder {
    private val digest = MessageDigest.getInstance("SHA-256")

    fun add(text: String) {
        digest.update(text.toByteArray(Charsets.UTF_8))
        digest.update(SEPARATOR)
    }

    fun finish(): String = HexFormat.of().formatHex(digest.digest())

    companion object {
        private const val SEPARATOR: Byte = 0
    }
}
