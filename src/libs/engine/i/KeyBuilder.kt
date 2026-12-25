package com.varlanv.koop.engine

import java.security.MessageDigest
import java.util.HexFormat

/** Builds a cache key out of several texts. */
class KeyBuilder {
    private val digest = MessageDigest.getInstance("SHA-256")

    /** Adds a part to the key; the order of parts matters. */
    fun add(text: String) {
        digest.update(text.toByteArray(Charsets.UTF_8))
        digest.update(SEPARATOR)
    }

    /** Returns the key of the added parts; call it only once. */
    fun finish(): String = HexFormat.of().formatHex(digest.digest())

    companion object {
        private const val SEPARATOR: Byte = 0
    }
}
