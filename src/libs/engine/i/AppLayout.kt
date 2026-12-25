package com.varlanv.koop.engine

import java.nio.file.Path

/** An app as found in a workspace, before it is built. */
class AppLayout(val name: String, val sources: Path)
