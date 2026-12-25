package com.varlanv.koop

import kotlin.system.exitProcess

/** Starts koop and ends the process with its exit code. */
fun main(args: Array<String>) {
    exitProcess(Koop.run(args.asList()))
}
