package com.varlanv.koop

class RunningCommand(val text: String, private val startedAtNanos: Long) {
    fun elapsedSeconds(): Long = (System.nanoTime() - startedAtNanos) / NANOS_IN_SECOND

    companion object {
        private const val NANOS_IN_SECOND = 1_000_000_000L
    }
}
