package com.varlanv.koop

import com.varlanv.koop.host.JavaBinary
import com.varlanv.koop.wire.Frames
import com.varlanv.koop.wire.KoopDirs
import com.varlanv.koop.wire.Request
import com.varlanv.koop.wire.WireStrings
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.Optional
import java.util.concurrent.TimeUnit

/** The user's side of koop, which talks to the daemon. */
class Client(private val dirs: KoopDirs, private val buildId: String) {
    private val address = UnixDomainSocketAddress.of(dirs.socket)

    /** Runs a command and returns its exit code; [args] start with the command name. */
    fun run(args: List<String>): Int {
        if (args[0] == Commands.STATUS && !daemonAlive()) {
            System.err.println("koop: no daemon running")
            return ExitCodes.OK
        }
        var attempt = 0
        while (attempt < MAX_ATTEMPTS) {
            val channel = connectOrSpawn()
            if (channel == null) {
                System.err.println("koop: daemon did not start, see ${dirs.daemonLog}")
                return ExitCodes.NO_DAEMON
            }
            val code = converse(channel, args)
            if (code != ExitCodes.RESTART) {
                return code
            }
            waitForDaemonExit()
            attempt++
        }
        System.err.println("koop: daemon keeps restarting, see ${dirs.daemonLog}")
        return ExitCodes.NO_DAEMON
    }

    /** Kills the daemon of this koop version, busy or not, and returns the exit code. */
    fun stop(): Int {
        if (!daemonAlive()) {
            System.err.println("koop: no daemon running")
            return ExitCodes.OK
        }
        val pid = if (Files.exists(dirs.pidFile)) Files.readString(dirs.pidFile).trim().toLongOrNull() else null
        val handle = if (pid == null) Optional.empty<ProcessHandle>() else ProcessHandle.of(pid)
        if (pid == null || handle.isEmpty || !isJava(handle.get())) {
            System.err.println("koop: daemon is starting, try again")
            return ExitCodes.FAILED
        }
        val process = handle.get()
        process.destroyForcibly()
        process.onExit().get(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        Files.deleteIfExists(dirs.socket)
        Files.deleteIfExists(dirs.pidFile)
        System.err.println("koop: daemon $pid killed")
        return ExitCodes.OK
    }

    private fun isJava(process: ProcessHandle): Boolean {
        val command = process.info().command()
        return command.isPresent && Path.of(command.get()).fileName.toString().startsWith(JAVA_PREFIX)
    }

    private fun converse(channel: SocketChannel, args: List<String>): Int {
        try {
            channel.use { open ->
                val output = DataOutputStream(BufferedOutputStream(Channels.newOutputStream(open)))
                val input = DataInputStream(BufferedInputStream(Channels.newInputStream(open)))
                val request = Request(buildId = buildId, cwd = WorkspaceRoot.clientDir.toString(), args = args)
                request.write(output)
                while (true) {
                    when (input.readUnsignedByte()) {
                        Frames.OUT -> {
                            System.out.print(WireStrings.read(input))
                            System.out.flush()
                        }

                        Frames.ERR -> {
                            System.err.print(WireStrings.read(input))
                            System.err.flush()
                        }

                        Frames.EXIT -> {
                            return input.readInt()
                        }

                        Frames.EXEC -> {
                            val command = WireStrings.readList(input)
                            open.close()
                            return ProcessBuilder(command).inheritIO().start().waitFor()
                        }

                        Frames.RESTART -> {
                            return ExitCodes.RESTART
                        }

                        else -> {
                            System.err.println("koop: unknown reply from daemon")
                            return ExitCodes.INTERNAL
                        }
                    }
                }
            }
        } catch (e: IOException) {
            System.err.println("koop: daemon connection lost")
            return ExitCodes.NO_DAEMON
        }
    }

    private fun connectOrSpawn(): SocketChannel? {
        val direct = connect()
        if (direct != null) {
            return direct
        }
        FileChannel.open(dirs.spawnLock, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { lockChannel ->
            lockChannel.lock().use {
                val afterLock = connect()
                if (afterLock != null) {
                    return afterLock
                }
                spawn()
                val deadline = System.nanoTime() + SPAWN_TIMEOUT_NANOS
                while (System.nanoTime() < deadline) {
                    val spawned = connect()
                    if (spawned != null) {
                        return spawned
                    }
                    Thread.sleep(POLL_MILLIS)
                }
                return null
            }
        }
    }

    private fun connect(): SocketChannel? {
        val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
        return try {
            channel.connect(address)
            channel
        } catch (e: IOException) {
            channel.close()
            null
        }
    }

    private fun spawn() {
        val command = DaemonCommand.jvm +
            "-D${KoopDirs.HOME_PROPERTY}=${dirs.home}" +
            "-D${KoopDirs.VERSION_PROPERTY}=${dirs.version}" +
            DaemonCommand.main
        val builder = ProcessBuilder(command)
        builder.directory(dirs.home.toFile())
        builder.redirectInput(ProcessBuilder.Redirect.PIPE)
        builder.redirectErrorStream(true)
        builder.redirectOutput(dirs.daemonLog.toFile())
        builder.start().outputStream.close()
    }

    private fun daemonAlive(): Boolean {
        FileChannel.open(dirs.lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            val lock = channel.tryLock()
            if (lock == null) {
                return true
            }
            lock.release()
            return false
        }
    }

    private fun waitForDaemonExit() {
        val deadline = System.nanoTime() + SPAWN_TIMEOUT_NANOS
        while (daemonAlive() && System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private object DaemonCommand {
        val jvm: List<String> = listOf(
            JavaBinary.background.toString(),
            DAEMON_HEAP_FLAG,
            NATIVE_ACCESS_FLAG,
            "-XX:G1PeriodicGCInterval=$IDLE_GC_MILLIS",
            "-XX:MinHeapFreeRatio=$MIN_HEAP_FREE_PERCENT",
            "-XX:MaxHeapFreeRatio=$MAX_HEAP_FREE_PERCENT",
        )
        val main: List<String> = listOf(
            "-cp",
            BuildId.classpath.joinToString(File.pathSeparator),
            Commands.MAIN_CLASS,
            Commands.DAEMON_FLAG,
        )
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val POLL_MILLIS = 5L
        private const val SPAWN_TIMEOUT_NANOS = 20_000_000_000L
        private const val STOP_TIMEOUT_SECONDS = 10L
        private const val DAEMON_HEAP_FLAG = "-Xmx4g"
        private const val IDLE_GC_MILLIS = 15_000
        private const val MIN_HEAP_FREE_PERCENT = 10
        private const val MAX_HEAP_FREE_PERCENT = 20
        private const val NATIVE_ACCESS_FLAG = "--enable-native-access=ALL-UNNAMED"
        private const val JAVA_PREFIX = "java"
    }
}
