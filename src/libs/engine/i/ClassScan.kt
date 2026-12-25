package com.varlanv.koop.engine

import java.lang.classfile.ClassFile
import java.lang.classfile.ClassModel
import java.lang.classfile.constantpool.ClassEntry
import java.lang.reflect.AccessFlag
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/** What koop needs to know about compiled classes. */
class ClassScan(val outputHash: String, val mainClasses: List<String>, val usesVector: Boolean) {
    companion object {
        private const val CLASS_SUFFIX = ".class"
        private const val MAIN_NAME = "main"
        private const val MAIN_DESCRIPTOR = "([Ljava/lang/String;)V"
        private const val VECTOR_PACKAGE = "jdk/incubator/vector/"

        /** Reads the classes in [classes]; main classes are collected only when [findMain] is true. */
        fun scan(classes: Path, findMain: Boolean): ClassScan {
            val digest = MessageDigest.getInstance("SHA-256")
            val mainClasses = ArrayList<String>()
            var usesVector = false
            for (file in FileTrees.listFiles(classes, "")) {
                val bytes = Files.readAllBytes(file)
                digest.update(FileTrees.relativeName(classes, file).toByteArray(Charsets.UTF_8))
                digest.update(bytes)
                if (!file.toString().endsWith(CLASS_SUFFIX)) {
                    continue
                }
                val mayUseVector = !usesVector && String(bytes, Charsets.ISO_8859_1).contains(VECTOR_PACKAGE)
                if (!mayUseVector && !findMain) {
                    continue
                }
                val model = ClassFile.of().parse(bytes)
                if (mayUseVector && referencesVector(model)) {
                    usesVector = true
                }
                if (findMain && hasMain(model)) {
                    mainClasses.add(model.thisClass().asInternalName().replace('/', '.'))
                }
            }
            return ClassScan(
                outputHash = HexFormat.of().formatHex(digest.digest()),
                mainClasses = mainClasses,
                usesVector = usesVector,
            )
        }

        private fun referencesVector(model: ClassModel): Boolean {
            for (entry in model.constantPool()) {
                if (entry is ClassEntry && entry.asInternalName().startsWith(VECTOR_PACKAGE)) {
                    return true
                }
            }
            return false
        }

        private fun hasMain(model: ClassModel): Boolean {
            for (method in model.methods()) {
                val flags = method.flags()
                if (method.methodName().equalsString(MAIN_NAME) &&
                    method.methodType().equalsString(MAIN_DESCRIPTOR) &&
                    flags.has(AccessFlag.PUBLIC) &&
                    flags.has(AccessFlag.STATIC)
                ) {
                    return true
                }
            }
            return false
        }
    }
}
