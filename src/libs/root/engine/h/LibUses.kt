package koop.engine

/** Says which other libs a lib uses. */
class LibUses internal constructor(private val lib: String) {
    internal val libs = ArrayList<Lib>()
    internal var finished = false

    /**
     * Makes the headers of [libs] visible to the headers and the implementation of this lib; fails when the lambda of
     * the lib has finished.
     */
    fun uses(vararg libs: Lib) {
        check(!finished) { "`uses` of lib `$lib` was called after its lambda had finished" }
        this.libs.addAll(libs)
    }
}
