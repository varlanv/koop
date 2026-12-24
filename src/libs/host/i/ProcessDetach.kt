package com.varlanv.koop.host

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout

object ProcessDetach {
    private const val NEW_SESSION_FUNCTION = "setsid"

    fun fromTerminal(): Boolean =
        when (HostOs.current) {
            HostOs.LINUX, HostOs.MAC -> newSession()
            HostOs.WINDOWS -> true
        }

    private fun newSession(): Boolean {
        val linker = Linker.nativeLinker()
        val symbol = linker.defaultLookup().find(NEW_SESSION_FUNCTION)
        if (symbol.isEmpty) {
            return false
        }
        val newSession = linker.downcallHandle(symbol.get(), FunctionDescriptor.of(ValueLayout.JAVA_INT))
        val sessionId = newSession.invoke() as Int
        return sessionId >= 0
    }
}
