package koop.engine

import java.nio.file.Path

/**
 * The libs and apps of a workspace. Each lib comes after the libs it uses. [errors] says how `build.kts` and the
 * directories disagree; when it is not empty, there are no libs.
 */
class WorkspaceLayout(val libs: List<LibLayout>, val apps: List<AppLayout>, val errors: List<String>) {
    companion object {
        private const val SOURCES_DIR = "src"
        private const val LIBS_DIR = "libs"
        private const val APPS_DIR = "apps"
        private const val HEADERS_DIR = "h"
        private const val IMPLEMENTATION_DIR = "i"
        private const val JARS_DIR = "jars"
        private const val JAR_SUFFIX = ".jar"
        private const val LIBS_PATH = "$SOURCES_DIR/$LIBS_DIR"

        /** Returns the jars of the workspace at [root]. */
        fun jars(root: Path): List<Path> = FileTrees.listFiles(root.resolve(JARS_DIR), JAR_SUFFIX)

        /** Returns the layout of the workspace at [root], whose `build.kts` described [build]. */
        fun scan(root: Path, build: Build): WorkspaceLayout {
            val sources = root.resolve(SOURCES_DIR)
            val libsDir = sources.resolve(LIBS_DIR)
            val errors = check(libsDir, build)
            val libs = if (errors.isEmpty()) libs(libsDir, build) else emptyList()
            val apps = FileTrees.listDirs(sources.resolve(APPS_DIR)).map { dir ->
                AppLayout(name = dir.fileName.toString(), sources = dir)
            }
            return WorkspaceLayout(libs = libs, apps = apps, errors = errors)
        }

        private fun libs(libsDir: Path, build: Build): List<LibLayout> {
            val layouts = LinkedHashMap<Lib, LibLayout>()
            for (lib in build.libs) {
                val dir = libsDir.resolve(lib.module.name).resolve(lib.name)
                layouts[lib] = LibLayout(
                    name = lib.module.name + "." + lib.name,
                    headers = dir.resolve(HEADERS_DIR),
                    implementation = dir.resolve(IMPLEMENTATION_DIR),
                    uses = lib.uses.distinct().map { used -> layouts.getValue(used) }.sortedBy { used -> used.name },
                )
            }
            return layouts.values.toList()
        }

        private fun check(libsDir: Path, build: Build): List<String> {
            val errors = ArrayList<String>()
            val modules = build.modules.groupBy { module -> module.name }
            val moduleDirs = dirNames(libsDir)
            for (dir in moduleDirs) {
                if (dir !in modules) {
                    errors.add("module `$dir` is not listed in build.kts, but $LIBS_PATH/$dir exists")
                }
            }
            for ((module, listed) in modules) {
                if (listed.size > 1) {
                    errors.add("module `$module` is listed twice in build.kts")
                }
                if (module !in moduleDirs) {
                    errors.add("module `$module` is listed in build.kts, but $LIBS_PATH/$module does not exist")
                    continue
                }
                checkLibs(
                    module = module,
                    libs = build.libs.filter { lib -> lib.module.name == module },
                    libDirs = dirNames(libsDir.resolve(module)),
                    errors = errors,
                )
            }
            for (lib in build.libs) {
                for (used in lib.uses.distinct()) {
                    val own = lib.module.name
                    val other = used.module.name
                    if (own != other && lib.module.uses.none { module -> module.name == other }) {
                        errors.add(
                            "lib `${lib.name}` of module `$own` uses lib `${used.name}` of module `$other`, " +
                                "but module `$own` does not use module `$other`",
                        )
                    }
                }
            }
            return errors
        }

        private fun checkLibs(module: String, libs: List<Lib>, libDirs: Set<String>, errors: MutableList<String>) {
            val listed = libs.groupBy { lib -> lib.name }
            for (dir in libDirs) {
                if (dir !in listed) {
                    errors.add(
                        "lib `$dir` of module `$module` is not listed in build.kts, " +
                            "but $LIBS_PATH/$module/$dir exists",
                    )
                }
            }
            for ((lib, same) in listed) {
                if (same.size > 1) {
                    errors.add("lib `$lib` is listed twice in module `$module` in build.kts")
                }
                if (lib !in libDirs) {
                    errors.add(
                        "lib `$lib` of module `$module` is listed in build.kts, " +
                            "but $LIBS_PATH/$module/$lib does not exist",
                    )
                }
            }
        }

        private fun dirNames(dir: Path): Set<String> =
            FileTrees.listDirs(dir).mapTo(LinkedHashSet()) { child -> child.fileName.toString() }
    }
}
