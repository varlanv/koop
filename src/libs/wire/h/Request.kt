package com.varlanv.koop.wire

import java.io.DataInputStream
import java.io.DataOutputStream

class Request(val buildId: String, val cwd: String, val args: List<String>) {
    fun write(stream: DataOutputStream) {
        stream.writeInt(Frames.PROTOCOL)
        WireStrings.write(stream, buildId)
        WireStrings.write(stream, cwd)
        WireStrings.writeList(stream, args)
        stream.flush()
    }

    companion object {
        fun read(stream: DataInputStream): Request? {
            if (stream.readInt() != Frames.PROTOCOL) {
                return null
            }
            val buildId = WireStrings.read(stream)
            val cwd = WireStrings.read(stream)
            val args = WireStrings.readList(stream)
            return Request(buildId = buildId, cwd = cwd, args = args)
        }
    }
}
