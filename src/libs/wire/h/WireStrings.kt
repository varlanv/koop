package com.varlanv.koop.wire

import java.io.DataInputStream
import java.io.DataOutputStream

/** Writes and reads texts as they travel between client and daemon. */
object WireStrings {
    /** Writes [text] in the form that [read] understands. */
    fun write(stream: DataOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        stream.writeInt(bytes.size)
        stream.write(bytes)
    }

    /** Reads a text written by [write]. */
    fun read(stream: DataInputStream): String {
        val size = stream.readInt()
        return String(stream.readNBytes(size), Charsets.UTF_8)
    }

    /** Writes [items] in the form that [readList] understands. */
    fun writeList(stream: DataOutputStream, items: List<String>) {
        stream.writeInt(items.size)
        for (item in items) {
            write(stream, item)
        }
    }

    /** Reads a list written by [writeList]. */
    fun readList(stream: DataInputStream): List<String> {
        val count = stream.readInt()
        val items = ArrayList<String>(count)
        for (i in 0 until count) {
            items.add(read(stream))
        }
        return items
    }
}
