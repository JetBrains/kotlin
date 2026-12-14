/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compiler.nativeimage

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.kotlin.cli.common.arguments.Argument
import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JSCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2MetadataCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.RemovedCompilerArguments
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.load.java.JvmAbi
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.zip.ZipFile

class CompilerArgumentsReachabilityMetadataTest {
    private data class MethodSignature(val name: String, val parameterTypes: List<String>) {
        override fun toString(): String = "$name(${parameterTypes.joinToString()})"
    }

    private class ReflectionEntry(val allDeclaredMethods: Boolean, val methods: Set<MethodSignature>)

    @Test
    fun allCompilerArgumentsAccessorsAreRegisteredForReflection() {
        val argumentsClasses = findArgumentsClasses()
        val requiredClasses = listOf(
            K2JVMCompilerArguments::class.java,
            K2JSCompilerArguments::class.java,
            KotlinWasmCompilerArguments::class.java,
            K2MetadataCompilerArguments::class.java,
            removedCompilerArgumentsClass,
        )
        assertTrue(argumentsClasses.containsAll(requiredClasses)) {
            "Compiler arguments classes scan is incomplete, found: ${argumentsClasses.map { it.name }}"
        }

        val reflectionEntries = loadReflectionEntries()
        val problems = argumentsClasses.mapNotNull { klass ->
            val entry = reflectionEntries[klass.name]
            if (entry?.allDeclaredMethods == true) return@mapNotNull null
            val missing = klass.argumentAccessors() - entry?.methods.orEmpty()
            when {
                missing.isEmpty() -> null
                entry == null -> "${klass.name}: no entry"
                else -> "${klass.name}: missing ${missing.sortedBy { it.name }.joinToString()}"
            }
        }

        assertTrue(problems.isEmpty()) {
            "Compiler arguments accessors are invoked via reflection by `parseCommandLineArguments`, " +
                    "but are not registered in $METADATA_PATH. " +
                    "Add `\"allDeclaredMethods\": true` to the following classes:\n" +
                    problems.joinToString("\n")
        }
    }

    private fun Class<*>.argumentAccessors(): Set<MethodSignature> =
        declaredFields
            .filter { it.isAnnotationPresent(Argument::class.java) }
            .flatMapTo(mutableSetOf()) { field ->
                listOf(
                    MethodSignature(JvmAbi.getterName(field.name), emptyList()),
                    MethodSignature(JvmAbi.setterName(field.name), listOf(field.type.typeName)),
                )
            }

    private fun loadReflectionEntries(): Map<String, ReflectionEntry> {
        val metadataFile = ForTestCompileRuntime.kotlinNativeImageResourcesPathForTests().resolve(METADATA_PATH)
        val root = Json.parseToJsonElement(metadataFile.readText()).jsonObject
        return root.getValue("reflection").jsonArray.mapNotNull { element ->
            val entry = element.jsonObject
            val type = (entry.getValue("type") as? JsonPrimitive)?.content ?: return@mapNotNull null
            type to ReflectionEntry(
                allDeclaredMethods = entry["allDeclaredMethods"]?.jsonPrimitive?.booleanOrNull == true,
                methods = entry["methods"]?.jsonArray.orEmpty().mapTo(mutableSetOf()) { it.jsonObject.toMethodSignature() },
            )
        }.toMap()
    }

    private fun JsonObject.toMethodSignature(): MethodSignature = MethodSignature(
        name = getValue("name").jsonPrimitive.content,
        parameterTypes = this["parameterTypes"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content },
    )

    private fun findArgumentsClasses(): List<Class<*>> {
        val packagePath = CommonToolArguments::class.java.`package`.name.replace('.', '/') + "/"
        val root = File(CommonToolArguments::class.java.protectionDomain.codeSource.location.toURI())
        val classFiles = if (root.isDirectory) {
            root.resolve(packagePath).listFiles().orEmpty().map { packagePath + it.name }
        } else {
            ZipFile(root).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        }
        val classLoader = CommonToolArguments::class.java.classLoader
        return classFiles
            .filter { it.startsWith(packagePath) && it.endsWith(".class") && '/' !in it.removePrefix(packagePath) }
            .map { classLoader.loadClass(it.removeSuffix(".class").replace('/', '.')) }
            .filter { klass ->
                !klass.isSynthetic &&
                        (CommonToolArguments::class.java.isAssignableFrom(klass) || klass == removedCompilerArgumentsClass)
            }
            .sortedBy { it.name }
    }

    companion object {
        private const val METADATA_PATH =
            "META-INF/native-image/org/jetbrains/kotlin/kotlin-compiler-embeddable/reachability-metadata.json"

        @Suppress("DEPRECATION_ERROR")
        private val removedCompilerArgumentsClass: Class<*> = RemovedCompilerArguments::class.java
    }
}
