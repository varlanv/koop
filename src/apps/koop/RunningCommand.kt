package com.varlanv.koop

/** A command in progress; its start time is a [System.nanoTime] value. */
class RunningCommand(val text: String, private val startedAtNanos: Long) {
    /** Returns how many whole seconds the command has been running. */
    fun elapsedSeconds(): Long = (System.nanoTime() - startedAtNanos) / NANOS_IN_SECOND

    companion object {
        private const val NANOS_IN_SECOND = 1_000_000_000L
    }
}
