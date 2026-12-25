package com.varlanv.koop.engine

/** The JVM options that koop chooses for apps. */
object JvmFlags {
    private val FAST = listOf("--enable-native-access=ALL-UNNAMED")
    private val FAST_VECTOR = FAST + "--add-modules=jdk.incubator.vector"
    private val DEBUG = FAST + "-ea"
    private val DEBUG_VECTOR = FAST_VECTOR + "-ea"

    /** Returns the JVM options to start an app with. */
    fun forApp(mode: BuildMode, usesVector: Boolean): List<String> =
        if (mode == BuildMode.DEBUG) {
            if (usesVector) DEBUG_VECTOR else DEBUG
        } else {
            if (usesVector) FAST_VECTOR else FAST
        }
}
