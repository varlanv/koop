package koop.engine

import koop.host.JavaBinary
import java.io.File
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** The [Engine] of koop. Creating it deletes the content of [stagingDir], so that directory must not be shared. */
class EngineImpl(private val toolchain: Toolchain, cacheDir: Path, stagingDir: Path) : Engine {
    private val cache = UnitCache(unitsDir = cacheDir.resolve("units"), stagingDir = stagingDir)
    private val compiler = KotlinCompiler(toolchain)
    private val distWriter = DistWriter()
    private val indexes = ConcurrentHashMap<Path, SourceIndex>()
    private val clashes = ConcurrentHashMap<Path, ClassClashes>()
    private val pool = Executors.newFixedThreadPool(COMPILE_SLOTS) { task ->
        val thread = Thread(null, task, "koop-compile", COMPILE_STACK_BYTES)
        thread.isDaemon = true
        thread
    }

    override fun build(root: Path, mode: BuildMode, console: Console): BuildOutcome {
        val jars = WorkspaceLayout.jars(root)
        val run = BuildRun(
            root = root,
            mode = mode,
            console = console,
            compiler = compiler,
            cache = cache,
            index = indexes.computeIfAbsent(root) { SourceIndex() },
            jars = jars,
        )

        val script = pool.submit(Callable { run.script() }).get().result ?: return failure(run)
        val description = BuildScript.run(script.classes, console) ?: return failure(run)
        val layout = WorkspaceLayout.scan(root, description)
        if (layout.errors.isNotEmpty()) {
            report(layout.errors, console)
            return failure(run)
        }

        val headers = LinkedHashMap<LibLayout, CompletableFuture<UnitOutcome>>()
        for (lib in layout.libs) {
            val used = lib.uses.map { other -> headers.getValue(other) }
            headers[lib] = after(used) { results ->
                run.unit(
                    name = HEADERS_UNIT_PREFIX + lib.name,
                    sourceRoots = listOf(lib.headers),
                    friend = null,
                    deps = results.filterNotNull(),
                    findMain = false,
                )
            }
        }
        val sortedLibs = layout.libs.sortedBy { lib -> lib.name }
        val implementations = sortedLibs.map { lib ->
            val used = lib.uses.map { other -> headers.getValue(other) }
            after(listOf(headers.getValue(lib)) + used) { results ->
                run.unit(
                    name = IMPLEMENTATION_UNIT_PREFIX + lib.name,
                    sourceRoots = listOf(lib.implementation),
                    friend = results.first(),
                    deps = results.drop(1).filterNotNull(),
                    findMain = false,
                )
            }
        }
        val libUnits = sortedLibs.zip(implementations) { lib, unit -> IMPLEMENTATION_UNIT_PREFIX + lib.name to unit } +
            sortedLibs.map { lib -> HEADERS_UNIT_PREFIX + lib.name to headers.getValue(lib) }
        val libOutcomes = awaitAll(libUnits.map { unit -> unit.second })
        val libClasses = classDirs(libUnits.map { unit -> unit.first }, libOutcomes)
        val found = clashes.computeIfAbsent(root) { ClassClashes() }
        val libClashes = found.find(libs = libClasses, apps = emptyList())
        report(libClashes, console)
        if (libClashes.isNotEmpty() || libOutcomes.any { outcome -> outcome.failed }) {
            return failure(run)
        }
        val appDeps = libOutcomes.mapNotNull { outcome -> outcome.result }

        val appUnits = layout.apps.map { app ->
            CompletableFuture.supplyAsync(
                {
                    run.unit(
                        name = APP_UNIT_PREFIX + app.name,
                        sourceRoots = listOf(app.sources),
                        friend = null,
                        deps = appDeps,
                        findMain = true,
                    )
                },
                pool,
            )
        }
        val appOutcomes = awaitAll(appUnits)
        val appClasses = classDirs(layout.apps.map { app -> APP_UNIT_PREFIX + app.name }, appOutcomes)
        val appClashes = found.find(libs = libClasses, apps = appClasses)
        report(appClashes, console)
        if (appClashes.isNotEmpty() || appOutcomes.any { outcome -> outcome.failed }) {
            return failure(run)
        }

        val apps = ArrayList<AppBuild>()
        for (i in layout.apps.indices) {
            val result = appOutcomes[i].result
            if (result == null) {
                continue
            }
            val units = listOf(result) + appDeps
            apps.add(
                AppBuild(
                    name = layout.apps[i].name,
                    mainClasses = result.mainClasses,
                    classDirs = units.map { unit -> unit.classes },
                    jars = listOf(toolchain.stdlib) + jars,
                    usesVector = units.any { unit -> unit.usesVector },
                ),
            )
        }
        return BuildOutcome(
            ok = true,
            apps = apps,
            compiledUnits = run.compiledUnits.get(),
            cachedUnits = run.cachedUnits.get(),
        )
    }

    override fun launchCommand(app: AppBuild, mainClass: String, mode: BuildMode): List<String> {
        val command = ArrayList<String>()
        command.add(JavaBinary.console.toString())
        command.addAll(JvmFlags.forApp(mode, app.usesVector))
        command.add("-cp")
        command.add((app.classDirs + app.jars).joinToString(File.pathSeparator))
        command.add(mainClass)
        return command
    }

    override fun dist(root: Path, app: AppBuild, mainClass: String, mode: BuildMode): Path? =
        distWriter.write(
            root = root,
            app = app,
            mainClass = mainClass,
            jvmFlags = JvmFlags.forApp(mode, app.usesVector),
        )

    /**
     * Runs [compile] on the pool with the results of [deps] once they are all done, without holding a thread while
     * waiting; it is skipped when one of them failed.
     */
    private fun after(
        deps: List<CompletableFuture<UnitOutcome>>,
        compile: (List<UnitResult?>) -> UnitOutcome,
    ): CompletableFuture<UnitOutcome> =
        CompletableFuture.allOf(*deps.toTypedArray()).thenApplyAsync(
            { _ ->
                val outcomes = deps.map { dep -> dep.join() }
                if (outcomes.any { outcome -> outcome.failed }) {
                    UnitOutcome(result = null, failed = true)
                } else {
                    compile(outcomes.map { outcome -> outcome.result })
                }
            },
            pool,
        )

    private fun awaitAll(units: List<CompletableFuture<UnitOutcome>>): List<UnitOutcome> {
        CompletableFuture.allOf(*units.toTypedArray()).join()
        return units.map { unit -> unit.join() }
    }

    private fun classDirs(names: List<String>, outcomes: List<UnitOutcome>): List<Pair<String, Path>> =
        names.zip(outcomes).mapNotNull { (name, outcome) -> outcome.result?.let { result -> name to result.classes } }

    private fun report(errors: List<String>, console: Console) {
        if (errors.isNotEmpty()) {
            console.err(errors.joinToString("") { error -> "koop: $error\n" })
        }
    }

    private fun failure(run: BuildRun): BuildOutcome =
        BuildOutcome(
            ok = false,
            apps = emptyList(),
            compiledUnits = run.compiledUnits.get(),
            cachedUnits = run.cachedUnits.get(),
        )

    companion object {
        private const val HEADERS_UNIT_PREFIX = "h."
        private const val IMPLEMENTATION_UNIT_PREFIX = "i."
        private const val APP_UNIT_PREFIX = "app."
        private const val COMPILE_STACK_BYTES = 64L * 1024 * 1024
        private val COMPILE_SLOTS = maxOf(1, Runtime.getRuntime().availableProcessors() / 2)
    }
}
