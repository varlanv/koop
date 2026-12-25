package com.varlanv.koop.engine

import com.varlanv.koop.host.JavaBinary
import java.io.File
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** The [Engine] of koop. Creating it deletes the content of [stagingDir], so that directory must not be shared. */
class EngineImpl(private val toolchain: Toolchain, cacheDir: Path, stagingDir: Path) : Engine {
    private val cache = UnitCache(unitsDir = cacheDir.resolve("units"), stagingDir = stagingDir)
    private val compiler = KotlinCompiler(toolchain)
    private val distWriter = DistWriter()
    private val indexes = ConcurrentHashMap<Path, SourceIndex>()
    private val pool = Executors.newFixedThreadPool(COMPILE_SLOTS) { task ->
        val thread = Thread(null, task, "koop-compile", COMPILE_STACK_BYTES)
        thread.isDaemon = true
        thread
    }

    override fun build(root: Path, mode: BuildMode, console: Console): BuildOutcome {
        val layout = WorkspaceLayout.scan(root)
        val run = BuildRun(
            root = root,
            mode = mode,
            console = console,
            compiler = compiler,
            cache = cache,
            index = indexes.computeIfAbsent(root) { SourceIndex() },
            jars = layout.jars,
        )

        val headerRoots = layout.libs.map { lib -> lib.headers }
        val headers = pool.submit(
            Callable { run.unit(name = HEADERS_UNIT, sourceRoots = headerRoots, deps = emptyList(), findMain = false) },
        ).get()
        if (headers.failed) {
            return failure(run)
        }
        val headerDeps = listOfNotNull(headers.result)

        val implementationTasks = layout.libs.map { lib ->
            pool.submit(
                Callable {
                    run.unit(
                        name = IMPLEMENTATION_UNIT_PREFIX + lib.name,
                        sourceRoots = listOf(lib.implementation),
                        deps = headerDeps,
                        findMain = false,
                    )
                },
            )
        }
        val implementations = implementationTasks.map { task -> task.get() }
        if (implementations.any { outcome -> outcome.failed }) {
            return failure(run)
        }
        val appDeps = implementations.mapNotNull { outcome -> outcome.result } + headerDeps

        val appTasks = layout.apps.map { app ->
            pool.submit(
                Callable {
                    run.unit(
                        name = APP_UNIT_PREFIX + app.name,
                        sourceRoots = listOf(app.sources),
                        deps = appDeps,
                        findMain = true,
                    )
                },
            )
        }
        val appOutcomes = appTasks.map { task -> task.get() }
        if (appOutcomes.any { outcome -> outcome.failed }) {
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
                    jars = listOf(toolchain.stdlib) + layout.jars,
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

    private fun failure(run: BuildRun): BuildOutcome =
        BuildOutcome(
            ok = false,
            apps = emptyList(),
            compiledUnits = run.compiledUnits.get(),
            cachedUnits = run.cachedUnits.get(),
        )

    companion object {
        private const val HEADERS_UNIT = "h"
        private const val IMPLEMENTATION_UNIT_PREFIX = "i."
        private const val APP_UNIT_PREFIX = "app."
        private const val COMPILE_STACK_BYTES = 64L * 1024 * 1024
        private val COMPILE_SLOTS = maxOf(1, Runtime.getRuntime().availableProcessors() / 2)
    }
}
