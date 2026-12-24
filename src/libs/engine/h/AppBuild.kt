package com.varlanv.koop.engine

import java.nio.file.Path

class AppBuild(
    val name: String,
    val mainClasses: List<String>,
    val classDirs: List<Path>,
    val jars: List<Path>,
    val usesVector: Boolean,
)
