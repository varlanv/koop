package koop.engine

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.net.URLClassLoader
import java.nio.file.Path
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil

/** Runs a compiled `build.kts`. */
object BuildScript {
    const val FILE = "build.kts"
    const val SOURCE_FILE = "BuildScript.kt"
    private const val CLASS_NAME = "BuildScriptKt"
    private const val FUNCTION_NAME = "build"
    private const val ENTRY_POINT = "fun koop.engine.Build.build()"

    /**
     * Calls `Build.build()` of [classes], which were compiled from [SOURCE_FILE], and returns what it described.
     * Returns null after telling [console] why when there is no such function or it throws.
     */
    fun run(classes: Path, console: Console): Build? =
        URLClassLoader(arrayOf(classes.toUri().toURL()), Build::class.java.classLoader).use { loader ->
            val function = find(loader)
            if (function == null) {
                console.err("koop: $FILE has no `$ENTRY_POINT`\n")
                null
            } else {
                call(function, console)
            }
        }

    private fun find(loader: ClassLoader): Method? =
        try {
            val facade = loader.loadClass(CLASS_NAME)
            val function = facade.getMethod(FUNCTION_NAME, Build::class.java)
            if (declaresExtension(facade)) function else null
        } catch (e: ClassNotFoundException) {
            null
        } catch (e: NoSuchMethodException) {
            null
        }

    private fun declaresExtension(facade: Class<*>): Boolean {
        val metadata = facade.getAnnotation(Metadata::class.java) ?: return false
        val (names, declarations) = JvmProtoBufUtil.readPackageDataFrom(metadata.data1, metadata.data2)
        return declarations.functionList.any { function ->
            names.getString(function.name) == FUNCTION_NAME &&
                (function.hasReceiverType() || function.hasReceiverTypeId()) &&
                function.valueParameterCount == 0
        }
    }

    private fun call(function: Method, console: Console): Build? {
        val build = Build()
        val thrown = try {
            val _ = function.invoke(null, build)
            return build
        } catch (e: InvocationTargetException) {
            e.cause
        } catch (e: ExceptionInInitializerError) {
            e.cause
        } catch (e: Error) {
            e
        }
        console.err("koop: $FILE failed: $thrown\n")
        return null
    }
}
