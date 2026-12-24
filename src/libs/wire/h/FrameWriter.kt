package com.varlanv.koop.wire

import java.io.DataOutputStream
import java.io.IOException

class FrameWriter(private val stream: DataOutputStream) {
    private var broken = false

    @Synchronized
    fun out(text: String) {
        text(Frames.OUT, text)
    }

    @Synchronized
    fun err(text: String) {
        text(Frames.ERR, text)
    }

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
