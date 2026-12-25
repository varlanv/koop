package koop.engine

/** How compiling a unit ended; [result] is null when it failed, was skipped or had nothing to compile. */
class UnitOutcome(val result: UnitResult?, val failed: Boolean)
