package com.varlanv.koop.engine

/** The result of a build; [apps] is empty when the build failed. */
class BuildOutcome(val ok: Boolean, val apps: List<AppBuild>, val compiledUnits: Int, val cachedUnits: Int)
