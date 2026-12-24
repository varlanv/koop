package com.varlanv.koop.engine

import java.nio.file.Path

class UnitResult(val classes: Path, val outputHash: String, val mainClasses: List<String>, val usesVector: Boolean)
