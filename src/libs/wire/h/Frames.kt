package com.varlanv.koop.wire

/** Constants of the protocol between client and daemon. */
object Frames {
    const val PROTOCOL = 1
    const val OUT = 1
    const val ERR = 2
    const val EXIT = 3
    const val EXEC = 4
    const val RESTART = 5
}
