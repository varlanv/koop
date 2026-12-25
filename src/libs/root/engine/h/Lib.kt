package koop.engine

/** A lib of the workspace, as listed in `build.kts`. */
class Lib internal constructor(internal val name: String, internal val module: Module, internal val uses: List<Lib>)
