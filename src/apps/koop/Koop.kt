package com.varlanv.koop

import com.varlanv.koop.engine.EngineImpl
import com.varlanv.koop.engine.Toolchain
import com.varlanv.koop.host.HostOs
import com.varlanv.koop.wire.KoopDirs

/** Entry point of the koop command line. */
object Koop {
    /** Carries out one koop command line and returns the exit code. */
    fun run(args: List<String>): Int {
        if (!HostOs.isSupported) {
            System.err.println("koop: OS `${HostOs.osName}` is not supported")
            return ExitCodes.UNSUPPORTED_OS
        }
        if (args.isEmpty() || args[0] == Commands.HELP || args[0] == Commands.HELP_FLAG) {
            print(Commands.USAGE)
            return ExitCodes.OK
        }
        val dirs = KoopDirs.resolve()
        val buildId = BuildId.current()
        if (args[0] == Commands.DAEMON_FLAG) {
            return daemon(dirs, buildId)
        }
        if (args[0] == Commands.UPGRADE) {
            return Upgrade(dirs).run(args)
        }
        val client = Client(dirs, buildId)
        if (args[0] == Commands.STOP) {
            return client.stop()
        }
        return client.run(args)
    }

    private fun daemon(dirs: KoopDirs, buildId: String): Int {
        val toolchain = Toolchain.current
        if (toolchain == null) {
            System.err.println("koop: kotlin-stdlib jar is missing from the classpath")
            return ExitCodes.FAILED
        }
        System.setProperty("kotlin.environment.keepalive", "true")
        val engine = EngineImpl(
            toolchain = toolchain,
            cacheDir = dirs.home,
            stagingDir = dirs.daemonDir.resolve("staging"),
        )
        return Daemon(dirs = dirs, buildId = buildId, engine = engine).serve()
    }
}
