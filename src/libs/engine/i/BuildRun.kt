package com.varlanv.koop.engine

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

/** A single build of a workspace, through which its units are compiled. */
class BuildRun(
    private val root: Path,
    private val mode: BuildMode,
    private val console: Console,
    private val compiler: KotlinCompiler,
    private val cache: UnitCache,
    private val index: SourceIndex,
    private val jars: List<Path>,
) {
    val compiledUnits = AtomicInteger()
    val cachedUnits = AtomicInteger()

    /** Compiles a unit unless it is cached, and blocks until done. */
    fun unit(name: String, sourceRoots: List<Path>, deps: List<UnitResult>, findMain: Boolean): UnitOutcome {
        val key = KeyBuilder()
        key.add(KEY_VERSION)
        key.add(Toolchain.kotlinVersion)
        key.add(Toolchain.jdkVersion)
        key.add(name)
        for (flag in compiler.flags(mode)) {
            key.add(flag)
        }
        val sourceCount = index.addSources(key, root, sourceRoots)
        if (sourceCount == 0) {
            return UnitOutcome(result = null, failed = false)
        }
        for (dep in deps) {
            key.add(dep.outputHash)
        }
        for (jar in jars) {
            key.add(index.hashOf(jar))
        }
        val unitKey = key.finish()
        val cached = cache.lookup(unitKey)
        if (cached != null) {
            cachedUnits.incrementAndGet()
            return UnitOutcome(result = cached, failed = false)
        }
        val startedAt = System.nanoTime()
        val staging = cache.newStaging()
        val messages = ByteArrayOutputStream()
        val ok = PrintStream(messages, false, Charsets.UTF_8).use { stream ->
            compiler.compile(
                moduleName = name,
                mode = mode,
                sourceRoots = sourceRoots,
                classpath = deps.map { dep -> dep.classes } + jars,
                outputDir = cache.classesOf(staging),
                messages = stream,
            )
        }
        val text = messages.toString(Charsets.UTF_8)
        if (text.isNotEmpty()) {
            console.err(text)
        }
        if (!ok) {
            cache.discard(staging)
            console.err("koop: $name failed\n")
            return UnitOutcome(result = null, failed = true)
        }
        val result = cache.commit(unitKey, staging, findMain)
        val elapsedMillis = (System.nanoTime() - startedAt) / NANOS_IN_MILLI
        console.err("koop: compiled $name ($sourceCount files) in $elapsedMillis ms\n")
        compiledUnits.incrementAndGet()
        return UnitOutcome(result = result, failed = result == null)
    }

    companion object {
        private const val KEY_VERSION = "koop-unit-1"
        private const val NANOS_IN_MILLI = 1_000_000L
    }
}
