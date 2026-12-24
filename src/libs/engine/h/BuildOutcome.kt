package com.varlanv.koop.engine

class BuildOutcome(val ok: Boolean, val apps: List<AppBuild>, val compiledUnits: Int, val cachedUnits: Int)
