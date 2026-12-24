package com.varlanv.koop.engine

object JvmFlags {
    fun forApp(mode: BuildMode, usesVector: Boolean): List<String> {
        val flags = ArrayList<String>()
        flags.add("--enable-native-access=ALL-UNNAMED")
        if (usesVector) {
            flags.add("--add-modules=jdk.incubator.vector")
        }
        if (mode == BuildMode.DEBUG) {
            flags.add("-ea")
        }
        return flags
    }
}
