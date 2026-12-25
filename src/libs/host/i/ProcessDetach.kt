package com.varlanv.koop.host

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle

/** Separates a process from the terminal that started it. */
object ProcessDetach {
    private const val NEW_SESSION_FUNCTION = "setsid"

    private val newSessionHandle: MethodHandle? by lazy { findNewSession() }

    /** Makes this process independent of its terminal; returns false when that failed. */
    fun fromTerminal(): Boolean =
        when (HostOs.current) {
            HostOs.LINUX, HostOs.MAC -> newSession()
            HostOs.WINDOWS -> true
        }

    private fun newSession(): Boolean {
        val handle = newSessionHandle ?: return false
        val sessionId = handle.invoke() as Int
        return sessionId >= 0
    }

    private fun findNewSession(): MethodHandle? {
        val linker = Linker.nativeLinker()
        val symbol = linker.defaultLookup().find(NEW_SESSION_FUNCTION)
        if (symbol.isEmpty) {
            return null
        }
        return linker.downcallHandle(symbol.get(), FunctionDescriptor.of(ValueLayout.JAVA_INT))
    }
}
