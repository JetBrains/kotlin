/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.api.DefaultTask
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.konan.target.BinaryFormat
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.target.binaryFormat
import org.jetbrains.kotlin.konan.target.pointerBits
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/**
 * Checks that Kotlin and C++ code of an SDK agree about the platform.
 *
 * The compiler only knows the target triple. Clang also gets the options of the SDK, which can change the platform.
 */
@DisableCachingByDefault(because = "It is faster to run Clang.")
abstract class CheckCustomSdkTarget @Inject constructor(private val execOperations: ExecOperations) : DefaultTask() {
    @get:Input
    abstract val target: Property<TargetDescription>

    @get:Input
    abstract val clang: Property<String>

    /** The arguments of Clang for the runtime. */
    @get:Input
    abstract val arguments: ListProperty<String>

    @TaskAction
    fun check() {
        val target = target.get()
        checkClangMacros(target, macros(arguments.get()), macros(listOf("-target", target.targetTriple.toString())))
    }

    private fun macros(arguments: List<String>): Map<String, String> {
        val output = ByteArrayOutputStream()
        execOperations.exec {
            commandLine(clang.get())
            args(arguments)
            // The arguments for the runtime can contain -Werror, but the preprocessor doesn't use all of them.
            args("-Wno-unused-command-line-argument", "-E", "-dM", "-x", "c", "-")
            standardInput = ByteArrayInputStream(ByteArray(0))
            standardOutput = output
        }
        return output.toString(Charsets.UTF_8).lines().map { it.split(' ', limit = 3) }.filter { it.size == 3 }
                .associate { (_, name, value) -> name to value }
    }
}

/** [macros] are the predefined macros of Clang for the runtime, and [defaults] are the ones for the triple of the [target]. */
internal fun checkClangMacros(target: TargetDescription, macros: Map<String, String>, defaults: Map<String, String>) {
    fun check(property: String, clang: Any, kotlin: Any) = require(clang == kotlin) {
        "Clang and Kotlin/Native use a different $property for the target '${target.name}': $clang and $kotlin. " +
                "Check the triple '${target.targetTriple}' and the options of Clang."
    }

    check("pointer size", macros.getValue("__SIZEOF_POINTER__").toInt() * 8, target.target.pointerBits())
    check("byte order", macros.getValue("__BYTE_ORDER__"), defaults.getValue("__BYTE_ORDER__"))
    // Clang has no macro for PE_COFF.
    fun format(isElf: Boolean) = if (isElf) "ELF" else "not ELF"
    check("object file format", format("__ELF__" in macros), format(target.target.binaryFormat() == BinaryFormat.ELF))
}
