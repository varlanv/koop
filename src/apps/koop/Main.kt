package com.varlanv.koop

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    exitProcess(Koop.run(args.asList()))
}
