package koop.engine

/** A module of the workspace, as listed in `build.kts`. */
class Module internal constructor(
    internal val name: String,
    internal val uses: List<Module>,
    private val libs: MutableList<Lib>,
) {
    /** Lists the lib in the directory [name] of this module; it uses no other lib. */
    @IgnorableReturnValue
    fun lib(name: String): Lib = lib(name) {}

    /** Lists the lib in the directory [name] of this module; [configure] says which other libs it uses. */
    @IgnorableReturnValue
    fun lib(name: String, configure: LibUses.() -> Unit): Lib {
        val uses = LibUses(lib = name)
        uses.configure()
        uses.finished = true
        val lib = Lib(name = name, module = this, uses = uses.libs)
        libs.add(lib)
        return lib
    }
}
