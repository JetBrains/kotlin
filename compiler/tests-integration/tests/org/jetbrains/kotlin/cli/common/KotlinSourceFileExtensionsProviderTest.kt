/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.io.FileUtil
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.extensions.KotlinSourceFileExtensionsProvider
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Pins the source collection of the custom file extensions that [KotlinSourceFileExtensionsProvider] returns: the
 * tree-based parse kinds collect the files with them from the source roots and as explicit roots, while, in another
 * compilation without the provider, the explicit ones are rejected with an error. The provider affects only the
 * compilation whose configuration registers it, also when both compilations share one application.
 */
class KotlinSourceFileExtensionsProviderTest {
    @TempDir
    lateinit var tempDir: Path

    private val parseTreeKinds = listOf(LightTreeParseTreeKind, KmpParseTreeKind)

    @Test
    fun customExtensionsAreCollectedOnlyForTheirCompilation() {
        val src = tempDir.resolve("src")
        writeSource(src.resolve("a.foo"))
        writeSource(src.resolve("b.kt"))
        writeSource(tempDir.resolve("c.foo"))

        val roots = listOf(src.toString(), tempDir.resolve("c.foo").toString())

        for (parseTreeKind in parseTreeKinds) {
            // Both environments are created before either is disposed, so the two compilations share one application.
            val disposableA = Disposer.newDisposable()
            val disposableB = Disposer.newDisposable()
            try {
                val configurationA = newConfiguration(roots, parseTreeKind)
                with(configurationA.extensionsStorage!!) {
                    KotlinSourceFileExtensionsProvider.registerExtension(FooKotlinSourceFileExtensionsProvider)
                }
                val environmentA = JvmCompilerEnvironmentFactory(configurationA, disposableA).projectEnvironment
                assertEquals(
                    listOf("c.foo", "src/a.foo", "src/b.kt").map(::expectedPath),
                    collectSources(configurationA, environmentA).allFiles.map { it.path },
                )
                assertTrue(configurationA.diagnosticsCollector.diagnostics.none { it.factory == CliDiagnostics.ROOTS_RESOLUTION_ERROR })

                val configurationB = newConfiguration(roots, parseTreeKind)
                val environmentB = JvmCompilerEnvironmentFactory(configurationB, disposableB).projectEnvironment
                assertEquals(
                    listOf("src/b.kt").map(::expectedPath),
                    collectSources(configurationB, environmentB).allFiles.map { it.path },
                )
                val rootsResolutionErrors = configurationB.diagnosticsCollector.diagnostics
                    .filter { it.factory == CliDiagnostics.ROOTS_RESOLUTION_ERROR }
                assertEquals(1, rootsResolutionErrors.size, rootsResolutionErrors.joinToString("\n"))
                assertTrue(
                    (rootsResolutionErrors.single() as KtDiagnosticWithoutSource)
                        .message.startsWith("Source entry is not a Kotlin file: ${expectedPath("c.foo")}"),
                )
            } finally {
                try {
                    disposeRootDisposable(disposableB)
                } finally {
                    disposeRootDisposable(disposableA)
                }
            }
        }
    }

    private fun newConfiguration(roots: List<String>, parseTreeKind: ParseTreeKind): CompilerConfiguration =
        CompilerConfiguration.create(parseTreeKind = parseTreeKind).apply {
            roots.forEach { addKotlinSourceRoot(it) }
        }

    private fun expectedPath(relativePath: String): String =
        FileUtil.toSystemIndependentName(tempDir.toFile().absoluteFile.normalize().resolve(relativePath).path)

    private fun writeSource(path: Path) {
        path.parent.createDirectories()
        path.writeText("fun f() {}")
    }

    private object FooKotlinSourceFileExtensionsProvider : KotlinSourceFileExtensionsProvider {
        override fun getKotlinSourceFileExtensions(): Collection<String> = listOf("foo")
    }
}
