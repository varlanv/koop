package koop.engine

/** What `build.kts` describes: the modules of the workspace and their libs. */
class Build internal constructor() {
    internal val modules = ArrayList<Module>()
    internal val libs = ArrayList<Lib>()

    /** Lists the module in `src/libs/<name>`, which uses no other module. */
    @IgnorableReturnValue
    fun module(name: String): Module = module(name) {}

    /** Lists the module in `src/libs/<name>`; [configure] says which other modules it uses. */
    @IgnorableReturnValue
    fun module(name: String, configure: ModuleUses.() -> Unit): Module {
        val uses = ModuleUses(module = name)
        uses.configure()
        uses.finished = true
        val module = Module(name = name, uses = uses.modules, libs = libs)
        modules.add(module)
        return module
    }
}
