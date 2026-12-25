package com.varlanv.koop

/** Exit codes of koop, and internal markers used where an exit code is expected. */
object ExitCodes {
    const val OK = 0
    const val FAILED = 1
    const val USAGE = 2
    const val BUSY = 3
    const val NO_DAEMON = 4
    const val UNSUPPORTED_OS = 5
    const val INTERNAL = 70
    const val HANDED_OVER = -1
    const val RESTART = -2
}
