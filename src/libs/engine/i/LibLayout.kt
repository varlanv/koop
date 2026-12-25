package com.varlanv.koop.engine

import java.nio.file.Path

/** A lib as found in a workspace; its directories may be missing. */
class LibLayout(val name: String, val headers: Path, val implementation: Path)
