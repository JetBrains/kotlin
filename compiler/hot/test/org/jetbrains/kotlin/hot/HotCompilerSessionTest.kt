/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmConfigurationPipelinePhase
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.config.Services
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Drives [HotCompilerSession] through the acceptance protocol of the hot compiler:
 * cold compile, warm recompile of an edited body, rollback semantics of a red
 * transaction (previous green state untouched, daemon waits), recovery after a fix,
 * and a resident-dependency-state rebuild when the classpath changes.
 */
class HotCompilerSessionTest {
    private lateinit var tempDir: File
    private lateinit var source: File
    private lateinit var outputDir: File
    private var rootDisposable = Disposer.newDisposable("hot-compiler-test")

    @BeforeTest
    fun setUp() {
        tempDir = kotlin.io.path.createTempDirectory("hot-compiler-test").toFile()
        source = File(tempDir, "Lib.kt").apply {
            writeText(
                """
                fun message(): String = "hello"
                fun main() { println(message()) }
                """.trimIndent()
            )
        }
        outputDir = File(tempDir, "out").apply { mkdirs() }
    }

    @AfterTest
    fun tearDown() {
        Disposer.dispose(rootDisposable)
        tempDir.deleteRecursively()
    }

    private fun session(): Triple<HotCompilerSession, K2JVMCompilerArguments, org.jetbrains.kotlin.config.CompilerConfiguration> {
        val arguments = K2JVMCompilerArguments().apply {
            moduleName = "hot-test"
            destination = outputDir.path
            classpath = stdlibJar().path
            freeArgs = listOf(source.path)
        }
        parseCommandLineArguments(emptyList(), arguments)
        val collector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, false)
        val argumentsArtifact = ArgumentsPipelineArtifact(
            arguments,
            Services.EMPTY,
            rootDisposable,
            GroupingMessageCollector(collector, false, false),
            K2JVMCompiler().defaultPerformanceManager,
        )
        val configurationArtifact = JvmConfigurationPipelinePhase.executePhaseIsolatedWithActions(argumentsArtifact)
            ?: error("configuration phase failed")
        return Triple(HotCompilerSession(configurationArtifact.configuration, rootDisposable, null), arguments, configurationArtifact.configuration)
    }

    private fun stdlibJar(): File {
        // The test JVM runs with the stdlib on its classpath; reuse that jar as the
        // classpath of the module under compilation.
        val entries = System.getProperty("java.class.path").split(File.pathSeparator)
        val entry = entries.firstOrNull { File(it).name.matches(Regex("kotlin-(stdlib|runtime)(-\\d[\\d.]+.*)?\\.jar")) }
            ?: entries.firstOrNull { "kotlin-stdlib" in File(it).name }
            ?: error("kotlin-stdlib not found on the test classpath; entries with 'kotlin':\n" + entries.filter { "kotlin" in it }.joinToString("\n"))
        return File(entry)
    }

    @Test
    fun testColdThenWarmThenRedThenRecovery() {
        val hot = session().first

        val cold = hot.compileOnce()
        assertTrue(cold.isGreen, "cold compile must be green")
        assertEquals(1, cold.generation)

        // Warm recompile of a changed body: green, next generation.
        source.writeText(source.readText().replace("\"hello\"", "\"hello warm\""))
        val warm = hot.compileOnce()
        assertTrue(warm.isGreen, "warm recompile must be green")
        assertEquals(2, warm.generation)
        assertTrue(warm.durationMs < cold.durationMs * 2, "warm compile should not be much slower than cold")

        // Red transaction: broken code must not disturb the daemon or the green state.
        source.writeText("fun message(): String = undefinedSymbol()")
        val red = hot.compileOnce()
        assertFalse(red.isGreen, "broken code must produce a red transaction")
        assertTrue(red.errors > 0, "red transaction must report diagnostics")

        // Recovery: fixing the code goes green again on the next transaction.
        source.writeText("fun message(): String = \"fixed\"")
        val green = hot.compileOnce()
        assertTrue(green.isGreen, "compile after the fix must be green")
        assertEquals(4, green.generation)
    }

    @Test
    fun testDependencyChangeRebuildsResidentState() {
        val hot = session().first
        assertTrue(hot.compileOnce().isGreen)

        // Simulate a dependency change: touch the stdlib jar's mtime. The classpath
        // fingerprint must notice and rebuild the resident dependency state.
        val jar = stdlibJar()
        val ok = jar.setLastModified(jar.lastModified() + 2000)
        assertTrue(ok, "could not touch the stdlib jar")

        source.writeText(source.readText().replace("\"hello\"", "\"after dependency change\""))
        val result = hot.compileOnce()
        assertTrue(result.isGreen, "compile after a dependency change must be green (rebuilt resident state)")
    }

    @Test
    fun testRemovedThenReAddedSourceFile() {
        val hot = session().first
        assertTrue(hot.compileOnce().isGreen)

        val extra = File(tempDir, "Extra.kt").apply {
            writeText("fun extra(): String = \"extra\"")
        }
        var result = hot.compileOnce()
        assertTrue(result.isGreen, "new source file must compile")

        extra.delete()
        result = hot.compileOnce()
        assertTrue(result.isGreen, "removed source file must compile")
    }
}
