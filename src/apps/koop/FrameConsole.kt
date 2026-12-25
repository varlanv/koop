package koop

import koop.engine.Console
import koop.wire.FrameWriter

/** A [Console] that sends the output to the client. */
class FrameConsole(private val writer: FrameWriter) : Console {
    override fun out(text: String) {
        writer.out(text)
    }

    override fun err(text: String) {
        writer.err(text)
    }
}
