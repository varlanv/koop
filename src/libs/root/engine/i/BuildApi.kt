package koop.engine

import java.nio.file.Files
import java.nio.file.Path

/** The declarations that `build.kts` is compiled against. */
object BuildApi {
    private const val CLASS_SUFFIX = ".class"

    private val classFiles: List<Pair<String, ByteArray>> = listOf(
        Build::class.java,
        Module::class.java,
        Lib::class.java,
        ModuleUses::class.java,
        LibUses::class.java,
    ).map { type -> fileName(type) to read(type) }

    /** Changes whenever these declarations change. */
    val hash: String = hashOfClassFiles()

    /** Writes these declarations into [dir] as class files. */
    fun write(dir: Path) {
        for ((name, bytes) in classFiles) {
            val file = dir.resolve(name)
            Files.createDirectories(file.parent)
            Files.write(file, bytes)
        }
    }

    private fun fileName(type: Class<*>): String = type.name.replace('.', '/') + CLASS_SUFFIX

    private fun read(type: Class<*>): ByteArray =
        checkNotNull(type.getResourceAsStream("/" + fileName(type))).use { input -> input.readBytes() }

    private fun hashOfClassFiles(): String {
        val key = KeyBuilder()
        for ((name, bytes) in classFiles) {
            key.add(name)
            key.add(String(bytes, Charsets.ISO_8859_1))
        }
        return key.finish()
    }
}
