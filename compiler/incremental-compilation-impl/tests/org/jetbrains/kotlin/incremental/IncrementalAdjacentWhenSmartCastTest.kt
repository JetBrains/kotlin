/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.incremental.testingUtils.assertEqualDirectories
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URLClassLoader

class IncrementalAdjacentWhenSmartCastTest : AbstractIncrementalJvmCompilerRunnerTest() {
    @Test
    fun testDefaultOverrideBecomesDelegatedAndBack() {
        val sourceRoot = File(workingDir, "src").apply { mkdirs() }
        val animal = File(sourceRoot, "Animal.kt")
        val use = File(sourceRoot, "Use.kt")
        val defaultOverride = """
            sealed interface Animal {
                interface Named { val name: String? }
                class Cat(n: Named) : Animal, Named by n {
                    final override val name: String? = n.name
                }
            }
        """.trimIndent()
        animal.writeText(defaultOverride)
        use.writeText(
            """
            fun pick(value: Any?): Boolean = true
            fun pick(value: String): Boolean = false

            fun selectedOverload(a: Animal) = when {
                a is Animal.Cat && a.name == null -> 0
                a is Animal.Cat && pick(a.name) -> 1
                else -> 2
            }

            fun probe(): Int = selectedOverload(Animal.Cat(object : Animal.Named {
                private var first = true
                override val name: String?
                    get() = if (first) {
                        first = false
                        "x"
                    } else null
            }))
            """.trimIndent()
        )

        val output = File(workingDir, "out").apply { mkdirs() }
        val cache = File(workingDir, "caches").apply { mkdirs() }

        fun build(cacheDir: File, outputDir: File): Set<String> {
            val args = createCompilerArguments(outputDir, workingDir).apply {
                parseCommandLineArguments(listOf("-XXLanguage:+SmartCastsFromAdjacentWhenConditions"), this)
            }
            val result = make(cacheDir, outputDir, listOf(sourceRoot), args)
            assertEquals(ExitCode.OK, result.exitCode, result.compileErrors.joinToString("\n"))
            return result.compiledSources.mapTo(mutableSetOf(), File::getName)
        }

        fun checkSelection(expected: Int, outputDir: File) {
            URLClassLoader(arrayOf(outputDir.toURI().toURL()), javaClass.classLoader).use { loader ->
                assertEquals(expected, loader.loadClass("UseKt").getMethod("probe").invoke(null))
            }
        }

        fun checkRound(step: String, expected: Int, expectedSources: Set<String>) {
            assertEquals(expectedSources, build(cache, output), step)
            checkSelection(expected, output)
            val freshOutput = File(workingDir, "$step-fresh-out").apply { mkdirs() }
            val freshCache = File(workingDir, "$step-fresh-cache").apply { mkdirs() }
            assertEquals(setOf(animal.name, use.name), build(freshCache, freshOutput), "$step fresh build")
            checkSelection(expected, freshOutput)
            assertEqualDirectories(freshOutput, output, forgiveExtraFiles = false)
        }

        val bothSources = setOf(animal.name, use.name)
        checkRound("initial", 2, bothSources)

        // Compile the caller against the cached default getter.
        use.appendText("\nfun beforeDelegation() = Unit\n")
        checkRound("cached-default", 2, setOf(use.name))

        // The property signature is unchanged, but delegation prevents the smart cast.
        animal.writeText(defaultOverride.replace("        final override val name: String? = n.name\n", ""))
        checkRound("delegated", 1, bothSources)

        // The cached delegated property must also remain ineligible.
        use.appendText("\nfun afterDelegation() = Unit\n")
        checkRound("cached-delegation", 1, setOf(use.name))

        animal.writeText(defaultOverride)
        checkRound("restored", 2, bothSources)
    }
}
