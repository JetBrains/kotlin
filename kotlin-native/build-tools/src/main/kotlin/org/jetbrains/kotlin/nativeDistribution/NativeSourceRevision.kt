/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.logging.Logging
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.of
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.io.writeProperties
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject

/**
 * The Kotlin `revision` in this checkout. It's `clean` if the compiler and the standard library have no local changes.
 * Otherwise, `reason` explains why.
 */
internal abstract class NativeSourceRevision : ValueSource<Map<String, String>, NativeSourceRevision.Parameters> {
    interface Parameters : ValueSourceParameters {
        val root: DirectoryProperty

        /** The revision of unmodified sources, if the caller knows it. */
        val revision: Property<String>
    }

    @get:Inject
    abstract val exec: ExecOperations

    override fun obtain(): Map<String, String> {
        parameters.revision.orNull?.let { return mapOf("revision" to it, "clean" to "true") }
        return try {
            val revision = git("rev-parse", "HEAD").trim()
            val changed = git("status", "--porcelain", "--no-renames", "--untracked-files=all", "-z").split('\u0000')
                    // Each entry starts with two status letters and a space.
                    .map { it.drop(3) }.filter { it.isNotEmpty() && !isRuntimeImplementation(it) }
            if (changed.isEmpty()) {
                mapOf("revision" to revision, "clean" to "true")
            } else {
                val files = changed.joinToString(limit = 5)
                mapOf("revision" to revision, "clean" to "false", "reason" to "The Kotlin checkout has modified files: $files.")
            }
        } catch (e: GradleException) {
            Logging.getLogger(NativeSourceRevision::class.java).debug("Cannot get the Kotlin revision", e)
            mapOf("revision" to "unknown", "clean" to "false", "reason" to "Git cannot determine the revision of the Kotlin checkout.")
        }
    }

    private fun git(vararg args: String): String {
        val output = ByteArrayOutputStream()
        exec.exec {
            workingDir(parameters.root)
            commandLine("git", "--no-optional-locks", *args)
            standardOutput = output
            errorOutput = ByteArrayOutputStream()
        }
        return output.toString(Charsets.UTF_8.name())
    }

    // An SDK includes its own build of the runtime. Kotlin sources and headers also affect the standard library
    // and the compiler, which reads the layout of runtime structures from compiler_interface.bc.
    private fun isRuntimeImplementation(path: String): Boolean =
            path.startsWith("kotlin-native/runtime/src/") &&
                    !path.startsWith("kotlin-native/runtime/src/compiler_interface/") &&
                    path.substringAfterLast('.') in setOf("c", "cc", "cpp", "cxx")
}

@DisableCachingByDefault(because = "Writes a small file.")
abstract class WriteNativeSourceRevision : DefaultTask() {
    @get:Input
    abstract val revision: MapProperty<String, String>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        output.get().asFile.toPath().writeProperties(Properties().apply { putAll(revision.get() - "reason") })
    }
}

fun Project.nativeSourceRevision(): Provider<Map<String, String>> = providers.of(NativeSourceRevision::class) {
    parameters.root.set(rootDir)
    parameters.revision.set(providers.gradleProperty("kotlin.native.sourceRevision"))
}
