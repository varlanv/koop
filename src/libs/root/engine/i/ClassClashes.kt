package koop.engine

import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds classes that more than one unit defines. It remembers what it read and what it found in order, so one instance
 * is meant to be kept between the builds of a workspace.
 */
class ClassClashes {
    private val classNames = ConcurrentHashMap<Path, List<String>>()
    private val passed = ConcurrentHashMap<Boolean, List<Pair<String, Path>>>()

    /**
     * Returns a message for each class that two of [libs], or one of [libs] and one of [apps], both define; apps may
     * define the same classes as each other. A unit is given as its name and its directory of classes.
     */
    fun find(libs: List<Pair<String, Path>>, apps: List<Pair<String, Path>>): List<String> {
        val units = libs + apps
        val withApps = apps.isNotEmpty()
        if (passed[withApps] == units) {
            return emptyList()
        }
        val definedBy = HashMap<String, MutableList<String>>()
        for ((unit, classes) in libs) {
            for (name in namesIn(classes)) {
                definedBy.getOrPut(name) { ArrayList() }.add(unit)
            }
        }
        for ((unit, classes) in apps) {
            for (name in namesIn(classes)) {
                definedBy[name]?.add(unit)
            }
        }
        val messages = definedBy.entries
            .filter { entry -> entry.value.size > 1 }
            .sortedBy { entry -> entry.key }
            .map { entry -> "class `${entry.key}` is defined by ${entry.value.sorted().joinToString(" and ")}" }
        if (messages.isEmpty()) {
            passed[withApps] = units
        }
        return messages
    }

    private fun namesIn(classes: Path): List<String> =
        classNames.computeIfAbsent(classes) {
            FileTrees.listFiles(classes, CLASS_SUFFIX)
                .map { file -> FileTrees.relativeName(classes, file) }
                .filter { name -> !name.startsWith(METADATA_PREFIX) }
                .map { name -> name.removeSuffix(CLASS_SUFFIX).replace('/', '.') }
        }

    companion object {
        private const val CLASS_SUFFIX = ".class"
        private const val METADATA_PREFIX = "META-INF/"
    }
}
