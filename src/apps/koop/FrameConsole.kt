package com.varlanv.koop

import com.varlanv.koop.engine.Console
import com.varlanv.koop.wire.FrameWriter

class FrameConsole(private val writer: FrameWriter) : Console {
    override fun out(text: String) {
        writer.out(text)
    }

    override fun err(text: String) {
        writer.err(text)
    }
}
