package com.varlanv.koop.engine

/** Receives output for the user, possibly from several threads. */
interface Console {
    /** Writes to the user's standard output, without adding a line break. */
    fun out(text: String)

    /** Writes to the user's standard error, without adding a line break. */
    fun err(text: String)
}
