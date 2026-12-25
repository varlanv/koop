package com.varlanv.koop.engine

/** How compiling a unit ended; [result] is null when it failed or had nothing to compile. */
class UnitOutcome(val result: UnitResult?, val failed: Boolean)
