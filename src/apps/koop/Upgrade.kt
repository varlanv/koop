package com.varlanv.koop

import com.varlanv.koop.engine.FileTrees
import com.varlanv.koop.host.JavaBinary
import com.varlanv.koop.wire.KoopDirs
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/** Moves a project to another koop version. */
class Upgrade(private val dirs: KoopDirs) {
    /** Upgrades the project of the current directory and returns the exit code; [args] start with the command name. */
    fun run(args: List<String>): Int {
        if (args.size > 2 || (args.size == 2 && !COMMIT.matches(args[1]))) {
            System.err.println("usage: koop upgrade [<commit>]")
            return ExitCodes.USAGE
        }
        if (DOWNLOAD_URL.isEmpty()) {
            System.err.println("koop: this koop was built from local sources and has no download address")
            return ExitCodes.FAILED
        }
        val project = WorkspaceRoot.find(WorkspaceRoot.clientDir, SHELL_SCRIPT)
        if (project == null) {
            System.err.println("koop: no $SHELL_SCRIPT in ${WorkspaceRoot.clientDir} or its parents")
            return ExitCodes.USAGE
        }
        val work = Files.createTempDirectory(dirs.home, WORK_PREFIX)
        try {
            val commit = args.getOrNull(1) ?: latestCommit(work)
            return upgrade(project = project, commit = commit, work = work)
        } catch (e: IOException) {
            System.err.println("koop: upgrade failed: ${e.message}")
            return ExitCodes.FAILED
        } finally {
            FileTrees.deleteRecursively(work)
        }
    }

    private fun latestCommit(work: Path): String {
        val refs = work.resolve(REFS_FILE)
        download(REFS_URL, refs)
        val master = MASTER_REF.find(Files.readString(refs, Charsets.ISO_8859_1))
            ?: throw IOException("no master branch at $DOWNLOAD_URL")
        return master.groupValues[1]
    }

    private fun upgrade(project: Path, commit: String, work: Path): Int {
        val bootstrap = work.resolve(BOOTSTRAP_FILE)
        download("$DOWNLOAD_URL/raw/$commit/$BOOTSTRAP_FILE", bootstrap)
        val command = listOf(
            JavaBinary.console.toString(),
            "-D${KoopDirs.HOME_PROPERTY}=${dirs.home}",
            bootstrap.toString(),
            commit,
            DOWNLOAD_URL,
            project.toString(),
        )
        val code = ProcessBuilder(command).inheritIO().start().waitFor()
        if (code != 0) {
            System.err.println("koop: upgrade to koop $commit failed")
            return ExitCodes.FAILED
        }
        return ExitCodes.OK
    }

    private fun download(url: String, file: Path) {
        try {
            val connection = URI.create(url).toURL().openConnection()
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.getInputStream().use { input ->
                val _ = Files.copy(input, file)
            }
        } catch (e: IOException) {
            throw IOException("cannot download $url: ${e.message}", e)
        }
    }

    companion object {
        private val COMMIT = Regex("[0-9a-f]{40}")
        private val MASTER_REF = Regex("([0-9a-f]{40}) refs/heads/master$", RegexOption.MULTILINE)
        private const val URL_PROPERTY = "koop.url"
        private const val TIMEOUT_MILLIS = 60_000
        private const val WORK_PREFIX = "upgrade."
        private const val REFS_FILE = "refs"
        private const val BOOTSTRAP_FILE = "Bootstrap.java"
        private const val SHELL_SCRIPT = "koop.sh"
        private val DOWNLOAD_URL = System.getProperty(URL_PROPERTY) ?: ""
        private val REFS_URL = "$DOWNLOAD_URL/info/refs?service=git-upload-pack"
    }
}
