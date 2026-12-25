package com.varlanv.koop.wire

import java.io.DataOutputStream
import java.io.IOException

/** Sends replies to a client; when the client is gone, they are dropped without an error. */
class FrameWriter(private val stream: DataOutputStream) {
    private var broken = false

    /** Sends text for the standard output of the client. */
    @Synchronized
    fun out(text: String) {
        text(Frames.OUT, text)
    }

    /** Sends text for the standard error of the client. */
    @Synchronized
    fun err(text: String) {
        text(Frames.ERR, text)
    }

    /** Tells the client that the command is done, with exit code [code]. */
    @Synchronized
    fun exit(code: Int) {
        if (broken) {
            return
        }
        try {
            stream.writeByte(Frames.EXIT)
            stream.writeInt(code)
            stream.flush()
        } catch (e: IOException) {
            broken = true
        }
    }

    /** Tells the client to run [command] itself, which ends the conversation. */
    @Synchronized
    fun exec(command: List<String>) {
        if (broken) {
            return
        }
        try {
            stream.writeByte(Frames.EXEC)
            WireStrings.writeList(stream, command)
            stream.flush()
        } catch (e: IOException) {
            broken = true
        }
    }

    /** Tells the client to send its command again to a new daemon, so this daemon must then exit. */
    @Synchronized
    fun restart() {
        if (broken) {
            return
        }
        try {
            stream.writeByte(Frames.RESTART)
            stream.flush()
        } catch (e: IOException) {
            broken = true
        }
    }

    private fun text(type: Int, text: String) {
        if (broken) {
            return
        }
        try {
            stream.writeByte(type)
            WireStrings.write(stream, text)
            stream.flush()
        } catch (e: IOException) {
            broken = true
        }
    }
}
