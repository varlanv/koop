package com.varlanv.koop.engine

import java.nio.file.Path

/** A built app, with what is needed to run or ship it. */
class AppBuild(
    val name: String,
    val mainClasses: List<String>,
    val classDirs: List<Path>,
    val jars: List<Path>,
    val usesVector: Boolean,
)
