package koop.engine

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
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

    /**
     * Compiles a unit unless it is cached, and blocks until done. It sees [deps], and [friend] together with its
     * `internal` declarations.
     */
    fun unit(
        name: String,
        sourceRoots: List<Path>,
        friend: UnitResult?,
        deps: List<UnitResult>,
        findMain: Boolean,
    ): UnitOutcome {
        val key = newKey(name, mode)
        val sourceCount = index.addSources(key, root, sourceRoots)
        if (sourceCount == 0) {
            return UnitOutcome(result = null, failed = false)
        }
        key.add(friend?.outputHash ?: "")
        for (dep in deps) {
            key.add(dep.outputHash)
        }
        for (jar in jars) {
            key.add(index.hashOf(jar))
        }
        val unitKey = key.finish()
        return cached(unitKey) ?: compile(
            name = name,
            key = unitKey,
            mode = mode,
            sourceRoots = sourceRoots,
            sourceCount = sourceCount,
            classpath = listOfNotNull(friend?.classes) + deps.map { dep -> dep.classes } + jars,
            friendPaths = listOfNotNull(friend?.classes),
            findMain = findMain,
            shown = { text -> text },
        )
    }

    /** Compiles the `build.kts` of the workspace unless it is cached, and blocks until done. */
    fun script(): UnitOutcome {
        val file = root.resolve(BuildScript.FILE)
        val source = Files.readAllBytes(file)
        val key = newKey(BuildScript.FILE, BuildMode.DEBUG)
        key.add(String(source, Charsets.ISO_8859_1))
        key.add(BuildApi.hash)
        val unitKey = key.finish()
        val cached = cached(unitKey)
        if (cached != null) {
            return cached
        }
        val work = cache.newStaging().toRealPath()
        try {
            val copy = work.resolve(BuildScript.SOURCE_FILE)
            Files.write(copy, source)
            val api = work.resolve(API_DIR)
            BuildApi.write(api)
            return compile(
                name = BuildScript.FILE,
                key = unitKey,
                mode = BuildMode.DEBUG,
                sourceRoots = listOf(copy),
                sourceCount = 1,
                classpath = listOf(api),
                friendPaths = emptyList(),
                findMain = false,
                shown = { text ->
                    text.replace(copy.toString(), file.toString())
                        .replace(FileTrees.slashed(copy), FileTrees.slashed(file))
                },
            )
        } finally {
            cache.discard(work)
        }
    }

    private fun newKey(name: String, mode: BuildMode): KeyBuilder {
        val key = KeyBuilder()
        key.add(KEY_VERSION)
        key.add(Toolchain.kotlinVersion)
        key.add(Toolchain.jdkVersion)
        key.add(name)
        for (flag in compiler.flags(mode)) {
            key.add(flag)
        }
        return key
    }

    private fun cached(key: String): UnitOutcome? {
        val cached = cache.lookup(key) ?: return null
        cachedUnits.incrementAndGet()
        return UnitOutcome(result = cached, failed = false)
    }

    private fun compile(
        name: String,
        key: String,
        mode: BuildMode,
        sourceRoots: List<Path>,
        sourceCount: Int,
        classpath: List<Path>,
        friendPaths: List<Path>,
        findMain: Boolean,
        shown: (String) -> String,
    ): UnitOutcome {
        val startedAt = System.nanoTime()
        val staging = cache.newStaging()
        val messages = ByteArrayOutputStream()
        val ok = PrintStream(messages, false, Charsets.UTF_8).use { stream ->
            compiler.compile(
                moduleName = name,
                mode = mode,
                sourceRoots = sourceRoots,
                classpath = classpath,
                friendPaths = friendPaths,
                outputDir = cache.classesOf(staging),
                messages = stream,
            )
        }
        val text = shown(messages.toString(Charsets.UTF_8))
        if (text.isNotEmpty()) {
            console.err(text)
        }
        if (!ok) {
            cache.discard(staging)
            console.err("koop: $name failed\n")
            return UnitOutcome(result = null, failed = true)
        }
        val result = cache.commit(key, staging, findMain)
        val elapsedMillis = (System.nanoTime() - startedAt) / NANOS_IN_MILLI
        console.err("koop: compiled $name ($sourceCount files) in $elapsedMillis ms\n")
        compiledUnits.incrementAndGet()
        return UnitOutcome(result = result, failed = result == null)
    }

    companion object {
        private const val KEY_VERSION = "koop-unit-2"
        private const val API_DIR = "api"
        private const val NANOS_IN_MILLI = 1_000_000L
    }
}
