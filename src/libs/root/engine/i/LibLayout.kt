package koop.engine

import java.nio.file.Path

/**
 * A lib of a workspace, with the libs it uses; [name] tells it apart from every other lib. Its directories of headers
 * and implementation may be missing.
 */
class LibLayout(val name: String, val headers: Path, val implementation: Path, val uses: List<LibLayout>)
