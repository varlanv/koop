package com.varlanv.koop.engine

import java.nio.file.Path

/** The libs, apps and jars of a workspace. */
class WorkspaceLayout(val libs: List<LibLayout>, val apps: List<AppLayout>, val jars: List<Path>) {
    companion object {
        private const val SOURCES_DIR = "src"
        private const val LIBS_DIR = "libs"
        private const val APPS_DIR = "apps"
        private const val HEADERS_DIR = "h"
        private const val IMPLEMENTATION_DIR = "i"
        private const val JARS_DIR = "jars"
        private const val JAR_SUFFIX = ".jar"

        /** Returns the layout of the workspace at [root]; missing parts are empty. */
        fun scan(root: Path): WorkspaceLayout {
            val sources = root.resolve(SOURCES_DIR)
            val libs = FileTrees.listDirs(sources.resolve(LIBS_DIR)).map { dir ->
                LibLayout(
                    name = dir.fileName.toString(),
                    headers = dir.resolve(HEADERS_DIR),
                    implementation = dir.resolve(IMPLEMENTATION_DIR),
                )
            }
            val apps = FileTrees.listDirs(sources.resolve(APPS_DIR)).map { dir ->
                AppLayout(name = dir.fileName.toString(), sources = dir)
            }
            val jars = FileTrees.listFiles(root.resolve(JARS_DIR), JAR_SUFFIX)
            return WorkspaceLayout(libs = libs, apps = apps, jars = jars)
        }
    }
}
