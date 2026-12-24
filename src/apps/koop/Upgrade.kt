package com.varlanv.koop

import com.varlanv.koop.engine.FileTrees
import com.varlanv.koop.host.JavaBinary
import com.varlanv.koop.wire.KoopDirs
import java.io.IOException
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

class Upgrade(private val dirs: KoopDirs) {
    fun run(args: List<String>): Int {
        if (args.size != 2) {
            System.err.println("usage: koop upgrade <version>")
            return ExitCodes.USAGE
        }
        val version = args[1]
        if (!VERSION.matches(version)) {
            System.err.println("koop: bad version `$version`")
            return ExitCodes.USAGE
        }
        val url = System.getProperty(URL_PROPERTY) ?: ""
        if (url.isEmpty()) {
            System.err.println("koop: this koop was built from local sources and has no download address")
            return ExitCodes.FAILED
        }
        val cwd = Path.of("").toAbsolutePath()
        val root = WorkspaceRoot.find(cwd)
        if (root == null) {
            System.err.println("koop: no ${Commands.ROOT_FILE} in $cwd or its parents")
            return ExitCodes.USAGE
        }
        val work = Files.createTempDirectory(dirs.home, WORK_PREFIX)
        try {
            return install(root = root, version = version, url = url, work = work)
        } catch (e: IOException) {
            System.err.println("koop: upgrade failed: ${e.message}")
            return ExitCodes.FAILED
        } finally {
            FileTrees.deleteRecursively(work)
        }
    }

    private fun install(root: Path, version: String, url: String, work: Path): Int {
        val bootstrap = work.resolve(BOOTSTRAP_FILE)
        val sources = work.resolve(SOURCES_FILE)
        download("$url/$version/$BOOTSTRAP_FILE", bootstrap)
        download("$url/$version/$SOURCES_FILE", sources)
        val sourcesHash = FileTrees.hashFile(sources)
        val java = JavaBinary.console(Path.of(System.getProperty("java.home")))
        val command = listOf(java.toString(), bootstrap.toString(), version, url, sourcesHash, dirs.home.toString())
        val code = ProcessBuilder(command).inheritIO().start().waitFor()
        if (code != 0) {
            System.err.println("koop: install of koop $version failed")
            return ExitCodes.FAILED
        }
        val pins = listOf(
            "KOOP_VERSION" to version,
            "KOOP_URL" to url,
            "BOOTSTRAP_SHA256" to FileTrees.hashFile(bootstrap),
            "SOURCES_SHA256" to sourcesHash,
        )
        val scripts = dirs.home.resolve(VERSIONS_DIR).resolve(version).resolve(SCRIPTS_DIR)
        val shell = root.resolve(SHELL_SCRIPT)
        Files.writeString(shell, pinned(Files.readString(scripts.resolve(SHELL_SCRIPT)), pins, "", ""))
        if (FileSystems.getDefault().supportedFileAttributeViews().contains(POSIX_VIEW)) {
            Files.setPosixFilePermissions(shell, PosixFilePermissions.fromString(EXECUTABLE))
        }
        val batchPins = pins.map { pin -> pin.first to pin.second.replace("%", "%%") }
        val batch = Files.readString(scripts.resolve(BATCH_SCRIPT))
        Files.writeString(root.resolve(BATCH_SCRIPT), pinned(batch, batchPins, "set \"", "\""))
        System.err.println("koop: $root now uses koop $version")
        return ExitCodes.OK
    }

    private fun pinned(text: String, pins: List<Pair<String, String>>, prefix: String, suffix: String): String {
        val lines = text.split(LINE_FEED).map { line ->
            val body = line.removeSuffix(CARRIAGE_RETURN)
            val pin = pins.firstOrNull { candidate -> body.startsWith("$prefix${candidate.first}=") }
            if (pin == null) {
                line
            } else {
                "$prefix${pin.first}=${pin.second}$suffix" + line.substring(body.length)
            }
        }
        return lines.joinToString(LINE_FEED)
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
        private val VERSION = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")
        private const val URL_PROPERTY = "koop.url"
        private const val TIMEOUT_MILLIS = 60_000
        private const val WORK_PREFIX = "upgrade."
        private const val BOOTSTRAP_FILE = "Bootstrap.java"
        private const val SOURCES_FILE = "koop.zip"
        private const val VERSIONS_DIR = "versions"
        private const val SCRIPTS_DIR = "scripts"
        private const val SHELL_SCRIPT = "koop.sh"
        private const val BATCH_SCRIPT = "koop.bat"
        private const val POSIX_VIEW = "posix"
        private const val EXECUTABLE = "rwxr-xr-x"
        private const val LINE_FEED = "\n"
        private const val CARRIAGE_RETURN = "\r"
    }
}
