package koop.engine

/** Says which other modules a module uses. */
class ModuleUses internal constructor(private val module: String) {
    internal val modules = ArrayList<Module>()
    internal var finished = false

    /** Lets the libs of this module use the libs of [modules]; fails when the lambda of the module has finished. */
    fun uses(vararg modules: Module) {
        check(!finished) { "`uses` of module `$module` was called after its lambda had finished" }
        this.modules.addAll(modules)
    }
}
