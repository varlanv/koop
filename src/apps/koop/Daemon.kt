package com.varlanv.koop

import com.varlanv.koop.engine.BuildMode
import com.varlanv.koop.engine.Engine
import com.varlanv.koop.host.ProcessDetach
import com.varlanv.koop.wire.FrameWriter
import com.varlanv.koop.wire.KoopDirs
import com.varlanv.koop.wire.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.ClosedChannelException
import java.nio.channels.FileChannel
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/** The background process that carries out commands for clients. */
class Daemon(private val dirs: KoopDirs, private val buildId: String, private val engine: Engine) {
    private val busy = ConcurrentHashMap<Path, RunningCommand>()
    private val connections = AtomicInteger()
    private val uptime = RunningCommand(text = Commands.DAEMON_FLAG, startedAtNanos = System.nanoTime())
    private val lockChannel = FileChannel.open(dirs.lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    private val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)

    @Volatile
    private var lastActivityNanos = System.nanoTime()

    /** Serves clients and blocks while doing so; may end the process instead of returning. */
    fun serve(): Int {
        if (lockChannel.tryLock() == null) {
            lockChannel.close()
            server.close()
            return ExitCodes.OK
        }
        Files.writeString(dirs.pidFile, PID)
        if (!ProcessDetach.fromTerminal()) {
            println("koop: daemon could not leave the terminal session")
            lockChannel.close()
            server.close()
            Files.deleteIfExists(dirs.pidFile)
            return ExitCodes.FAILED
        }
        Files.deleteIfExists(dirs.socket)
        server.bind(UnixDomainSocketAddress.of(dirs.socket))
        Thread.ofPlatform().daemon(true).name("koop-idle").start { watchIdle() }
        while (true) {
            val connection = try {
                server.accept()
            } catch (e: ClosedChannelException) {
                return ExitCodes.OK
            }
            Thread.ofPlatform().name("koop-connection").start { handle(connection) }
        }
    }

    private fun handle(connection: SocketChannel) {
        connections.incrementAndGet()
        try {
            connection.use { open ->
                val input = DataInputStream(BufferedInputStream(Channels.newInputStream(open)))
                val writer = FrameWriter(DataOutputStream(BufferedOutputStream(Channels.newOutputStream(open))))
                val request = Request.read(input)
                if (request == null || request.buildId != buildId) {
                    giveWay(writer)
                    return
                }
                val code = try {
                    dispatch(request, writer)
                } catch (e: Throwable) {
                    val trace = StringWriter()
                    e.printStackTrace(PrintWriter(trace))
                    writer.err("koop: internal error\n$trace")
                    ExitCodes.INTERNAL
                }
                if (code != ExitCodes.HANDED_OVER) {
                    writer.exit(code)
                }
            }
        } catch (e: IOException) {
            println("koop: connection failed: $e")
        } finally {
            lastActivityNanos = System.nanoTime()
            connections.decrementAndGet()
        }
    }

    private fun giveWay(writer: FrameWriter) {
        if (busy.isEmpty()) {
            writer.restart()
            shutdown()
        }
        writer.err("koop: the running daemon belongs to another koop build and is busy\n${busyText()}")
        writer.exit(ExitCodes.BUSY)
    }

    private fun dispatch(request: Request, writer: FrameWriter): Int {
        val args = request.args
        if (args.isEmpty()) {
            return ExitCodes.USAGE
        }
        return when (args[0]) {
            Commands.STATUS -> {
                status(writer)
            }

            Commands.BUILD, Commands.RUN, Commands.DIST -> {
                workspaceCommand(request, writer)
            }

            else -> {
                writer.err("koop: unknown command `${args[0]}`\n${Commands.USAGE}")
                ExitCodes.USAGE
            }
        }
    }

    private fun status(writer: FrameWriter): Int {
        writer.out("koop daemon pid $PID, up ${uptime.elapsedSeconds()} s\n${busyText()}")
        return ExitCodes.OK
    }

    private fun busyText(): String {
        val text = StringBuilder()
        for (entry in busy.entries) {
            text.append("busy ").append(entry.key).append(": `").append(entry.value.text).append("` for ")
            text.append(entry.value.elapsedSeconds()).append(" s\n")
        }
        return text.toString()
    }

    private fun workspaceCommand(request: Request, writer: FrameWriter): Int {
        val root = WorkspaceRoot.find(Path.of(request.cwd))
        if (root == null) {
            writer.err("koop: no ${Commands.ROOT_FILE} in ${request.cwd} or its parents\n")
            return ExitCodes.USAGE
        }
        val command = RunningCommand(text = request.args.joinToString(" "), startedAtNanos = System.nanoTime())
        val running = busy.putIfAbsent(root, command)
        if (running != null) {
            val seconds = running.elapsedSeconds()
            writer.err("koop: workspace $root is busy: `${running.text}` has been running for $seconds s\n")
            return ExitCodes.BUSY
        }
        try {
            return execute(root, request.args, writer)
        } finally {
            busy.remove(root)
        }
    }

    private fun execute(root: Path, args: List<String>, writer: FrameWriter): Int {
        var mode = BuildMode.DEBUG
        var position = 1
        while (position < args.size && args[position].startsWith(Commands.FLAG_PREFIX)) {
            if (args[position] != Commands.FAST_FLAG) {
                writer.err("koop: unknown flag `${args[position]}`\n")
                return ExitCodes.USAGE
            }
            mode = BuildMode.FAST
            position++
        }
        val rest = args.subList(position, args.size)

        val startedAt = System.nanoTime()
        val outcome = engine.build(root = root, mode = mode, console = FrameConsole(writer))
        val millis = (System.nanoTime() - startedAt) / NANOS_IN_MILLI
        if (!outcome.ok) {
            writer.err("koop: build failed in $millis ms\n")
            return ExitCodes.FAILED
        }
        writer.err("koop: build ok in $millis ms (${outcome.compiledUnits} compiled, ${outcome.cachedUnits} cached)\n")
        if (args[0] == Commands.BUILD) {
            return ExitCodes.OK
        }

        val appNames = outcome.apps.joinToString(", ") { app -> app.name }
        if (rest.isEmpty()) {
            writer.err("koop: `${args[0]}` needs an app name; apps: $appNames\n")
            return ExitCodes.USAGE
        }
        val app = outcome.apps.firstOrNull { candidate -> candidate.name == rest[0] }
        if (app == null) {
            writer.err("koop: no app `${rest[0]}`; apps: $appNames\n")
            return ExitCodes.USAGE
        }
        if (app.mainClasses.size != 1) {
            val found = app.mainClasses.joinToString(", ")
            writer.err("koop: app `${app.name}` needs exactly one main function, found ${app.mainClasses.size}: $found\n")
            return ExitCodes.FAILED
        }
        val mainClass = app.mainClasses[0]
        if (args[0] == Commands.RUN) {
            val command = engine.launchCommand(app = app, mainClass = mainClass, mode = mode)
            writer.exec(command + rest.subList(1, rest.size))
            return ExitCodes.HANDED_OVER
        }
        val dist = engine.dist(root = root, app = app, mainClass = mainClass, mode = mode)
        if (dist == null) {
            writer.err("koop: build/dist/${app.name} is in use and cannot be replaced\n")
            return ExitCodes.FAILED
        }
        writer.err("koop: dist written to $dist\n")
        return ExitCodes.OK
    }

    private fun watchIdle() {
        while (true) {
            Thread.sleep(IDLE_CHECK_MILLIS)
            val idleNanos = System.nanoTime() - lastActivityNanos
            if (connections.get() == 0 && busy.isEmpty() && idleNanos > IDLE_LIMIT_NANOS) {
                shutdown()
            }
        }
    }

    private fun shutdown(): Nothing {
        server.close()
        Files.deleteIfExists(dirs.socket)
        Files.deleteIfExists(dirs.pidFile)
        exitProcess(ExitCodes.OK)
    }

    companion object {
        private const val NANOS_IN_MILLI = 1_000_000L
        private const val IDLE_CHECK_MILLIS = 60_000L
        private const val IDLE_LIMIT_NANOS = 2L * 60 * 60 * 1_000_000_000
        private val PID = ProcessHandle.current().pid().toString()
    }
}
