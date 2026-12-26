/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import com.intellij.openapi.util.io.FileUtil
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.extensions.KotlinSourceFileExtensionsProvider
import org.jetbrains.kotlin.fir.extensions.AdditionalSourceFilesInput
import org.jetbrains.kotlin.fir.extensions.CollectAdditionalSourceFilesExtension
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Pins when [collectSources] calls its suppliers with the tree-based parse kinds: the project environment never, and the input of
 * [CollectAdditionalSourceFilesExtension] only if an applicable extension meets a non-`.kt` source.
 */
class SourceCollectionSuppliersTest {
    @TempDir
    lateinit var tempDir: Path

    private val parseTreeKinds = listOf(LightTreeParseTreeKind, KmpParseTreeKind)

    @Test
    fun ordinarySourcesCallNoSupplier() {
        writeSource(tempDir.resolve("src/a.kt"))
        writeSource(tempDir.resolve("src/b.foo"))
        for (parseTreeKind in parseTreeKinds) {
            val configuration = newConfiguration(parseTreeKind, AddingExtension(isApplicable = true, tempDir.resolve("extra.kt")))
            val counter = SupplierCounter()
            val sources = counter.collect(configuration)
            assertEquals(listOf("src/a.kt"), sources.map(::relativePath), parseTreeKind.toString())
            assertEquals(0, counter.inputCalls)
        }
    }

    @Test
    fun inapplicableExtensionCallsNoSupplier() {
        writeSource(tempDir.resolve("src/a.kt"))
        writeSource(tempDir.resolve("src/b.foo"))
        for (parseTreeKind in parseTreeKinds) {
            val configuration = newConfiguration(parseTreeKind, AddingExtension(isApplicable = false, tempDir.resolve("extra.kt")))
            configuration.registerFooExtension()
            val counter = SupplierCounter()
            val sources = counter.collect(configuration)
            assertEquals(listOf("src/a.kt", "src/b.foo"), sources.map(::relativePath), parseTreeKind.toString())
            assertEquals(0, counter.inputCalls)
        }
    }

    @Test
    fun applicableExtensionGetsTheInputForEachOtherSource() {
        writeSource(tempDir.resolve("src/a.kt"))
        writeSource(tempDir.resolve("src/b.foo"))
        writeSource(tempDir.resolve("src/c.foo"))
        writeSource(tempDir.resolve("extra.kt"))
        for (parseTreeKind in parseTreeKinds) {
            val configuration = newConfiguration(parseTreeKind, AddingExtension(isApplicable = true, tempDir.resolve("extra.kt")))
            configuration.registerFooExtension()
            val counter = SupplierCounter()
            val sources = counter.collect(configuration)
            assertEquals(listOf("extra.kt", "src/a.kt", "src/b.foo", "src/c.foo"), sources.map(::relativePath), parseTreeKind.toString())
            // the input is requested per non-`.kt` source to which the extension applies, never the project environment
            assertEquals(2, counter.inputCalls)
        }
    }

    private class SupplierCounter {
        var inputCalls = 0

        fun collect(configuration: CompilerConfiguration): List<KtSourceFile> =
            collectSources(
                configuration,
                additionalSourceFilesInput = {
                    inputCalls++
                    TestInput(configuration)
                },
                projectEnvironment = { error("The tree-based parse kinds must not request the project environment") },
            ).allFiles.sortedBy { it.path }
    }

    private class TestInput(override val configuration: CompilerConfiguration) : AdditionalSourceFilesInput {
        override val compilationEnvironment: JvmCompilationEnvironment
            get() = error("Not used")

        override fun updateClasspath(classpath: List<Path>) = error("Not used")

        override fun findSourceFile(file: Path): KtSourceFile = KtIoFileSourceFile(file.toFile())
    }

    private class AddingExtension(private val isApplicable: Boolean, private val extraFile: Path) : CollectAdditionalSourceFilesExtension() {
        override fun isApplicable(configuration: CompilerConfiguration): Boolean = isApplicable

        override fun collectSources(input: AdditionalSourceFilesInput, sources: Iterable<KtSourceFile>): Iterable<KtSourceFile> =
            sources + listOfNotNull(input.findSourceFile(extraFile))
    }

    private fun newConfiguration(parseTreeKind: ParseTreeKind, extension: CollectAdditionalSourceFilesExtension): CompilerConfiguration =
        CompilerConfiguration.create(parseTreeKind = parseTreeKind).apply {
            addKotlinSourceRoot(tempDir.resolve("src").toString())
            with(extensionsStorage!!) {
                CollectAdditionalSourceFilesExtension.registerExtension(extension)
            }
        }

    private fun CompilerConfiguration.registerFooExtension() {
        with(extensionsStorage!!) {
            KotlinSourceFileExtensionsProvider.registerExtension(object : KotlinSourceFileExtensionsProvider {
                override fun getKotlinSourceFileExtensions(): Collection<String> = listOf("foo")
            })
        }
    }

    private fun relativePath(source: KtSourceFile): String {
        val root = tempDir.toAbsolutePath().normalize()
        return FileUtil.toSystemIndependentName(root.relativize(Path(source.path!!).toAbsolutePath().normalize()).toString())
    }

    private fun writeSource(path: Path) {
        path.parent.createDirectories()
        path.writeText("fun f() {}")
    }
}
