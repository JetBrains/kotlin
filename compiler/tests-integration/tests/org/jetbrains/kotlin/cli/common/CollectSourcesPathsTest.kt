/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.DeprecatedVirtualFileSystem
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Pins the paths of the collected Kotlin sources: absolute, normalized and system-independent, with symbolic links kept as given,
 * the same for the tree-based and the PSI parse kinds. Sorted source order, diagnostics and IC source tracking depend on them.
 *
 * Also pins the collected source texts and the errors reported for the source roots, the same for all parse kinds, and that the
 * tree-based parse kinds collect the sources by path, without the local VirtualFileSystem.
 */
class CollectSourcesPathsTest {
    @TempDir
    lateinit var tempDir: Path

    private val parseTreeKinds = listOf(LightTreeParseTreeKind, PsiParseTreeKind, KmpParseTreeKind)

    private val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    @Test
    fun nonNormalizedRoots() {
        val src = tempDir.resolve("src")
        writeSource(src.resolve("a/A.kt"))
        writeSource(src.resolve("b/B.kt"))
        writeSource(tempDir.resolve("other/C.kt"))
        writeSource(tempDir.resolve("script.kts"))

        // The roots relative to the working directory are pinned in a forked JVM, see
        // relativeRootsCollectTheSameSourcesForAllParseKinds: the working directory of the test can be on another drive
        val roots = listOf(
            tempDir.resolve("src/./a/../b/..").toString(),
            tempDir.resolve("src/../other/./C.kt").toString(),
            tempDir.resolve("script.kts").toString(),
        )
        val expected = listOf("other/C.kt", "script.kts", "src/a/A.kt", "src/b/B.kt").map(::expectedPath)

        for (parseTreeKind in parseTreeKinds) {
            assertEquals(expected, collectSourcePaths(roots, parseTreeKind), "$parseTreeKind: unexpected collected source paths")
        }
    }

    @Test
    fun relativeRootsCollectTheSameSourcesForAllParseKinds() {
        val workingDirectory = tempDir.resolve("cwd")
        writeSource(workingDirectory.resolve("src/a/A.kt"))
        writeSource(workingDirectory.resolve("src/b/B.kt"))

        // Each root is collected on its own, so a rejected root can't be hidden by the sources of the other one; the missing root
        // checks that rejections are reported
        val roots = listOf("src", ".", "./src/..", "./missing")
        val expected = mapOf(
            "src" to listOf("source\tsrc/a/A.kt", "source\tsrc/b/B.kt"),
            "." to listOf("source\tsrc/a/A.kt", "source\tsrc/b/B.kt"),
            "./src/.." to listOf("source\tsrc/a/A.kt", "source\tsrc/b/B.kt"),
            "./missing" to listOf("error\t${CliDiagnostics.ROOTS_RESOLUTION_ERROR.name}"),
        )
        for (parseTreeKind in parseTreeKinds) {
            assertEquals(
                expected,
                collectSourcesInForkedJvm(workingDirectory, roots, parseTreeKind),
                "$parseTreeKind: unexpected sources or errors for the roots relative to the working directory",
            )
        }
    }

    @Test
    fun symlinkedRootsAreNotResolved() {
        assumeFalse(SystemInfo.isWindows, "Creating symbolic links needs privileges on Windows")
        val src = tempDir.resolve("src")
        writeSource(src.resolve("a/A.kt"))
        writeSource(tempDir.resolve("target/T.kt"))
        Files.createSymbolicLink(tempDir.resolve("link"), src)
        Files.createSymbolicLink(tempDir.resolve("L.kt"), tempDir.resolve("target/T.kt"))

        val roots = listOf(tempDir.resolve("link").toString(), tempDir.resolve("L.kt").toString())
        val expected = listOf("L.kt", "link/a/A.kt").map(::expectedPath)

        for (parseTreeKind in parseTreeKinds) {
            assertEquals(expected, collectSourcePaths(roots, parseTreeKind), "$parseTreeKind: unexpected collected source paths")
        }
    }

    @Test
    fun sourceTextIsTheSameForAllParseKinds() {
        val src = tempDir.resolve("src")
        writeSource(src.resolve("plain.kt"))
        writeSourceWithBom(src.resolve("bom.kt"), "package bom\n\nfun answer() = 42\n")
        writeSourceWithBom(src.resolve("bom.kts"), "println(1)\n")

        val expectedTextsByPath = listOf(
            "src/bom.kt" to "package bom\n\nfun answer() = 42\n",
            "src/bom.kts" to "println(1)\n",
            "src/plain.kt" to "fun f() {}",
        ).associate { expectedPath(it.first) to it.second }

        val textsByPathByKind = parseTreeKinds.associateWith { parseTreeKind ->
            collectSourceFiles(listOf(src.toString()), parseTreeKind).associate { it.path to it.readContentsAsText() }
        }

        // The expected texts never start with the byte order mark of the fixture files, which pins the same for every parse kind
        for (parseTreeKind in parseTreeKinds) {
            assertEquals(expectedTextsByPath, textsByPathByKind.getValue(parseTreeKind), "$parseTreeKind: unexpected source texts")
        }
    }

    @Test
    fun emptySourcePathIsNotFoundForAllParseKinds() {
        for (parseTreeKind in parseTreeKinds) {
            val diagnosticsCollector = DiagnosticsCollectorImpl()
            val sources = collectSourceFiles(listOf(""), parseTreeKind, diagnosticsCollector)

            assertTrue(sources.isEmpty(), "$parseTreeKind: expected no sources from an empty source root")

            val reportedErrors = diagnosticsCollector.diagnostics.filterIsInstance<KtDiagnosticWithoutSource>()
            assertEquals(
                listOf(CliDiagnostics.ROOTS_RESOLUTION_ERROR),
                reportedErrors.map { it.factory },
                "$parseTreeKind: unexpected diagnostics for an empty source root",
            )
            assertTrue(
                reportedErrors.all { "Source file or directory not found" in it.message },
                "$parseTreeKind: the empty source root must be reported as not found, got: ${reportedErrors.map { it.message }}",
            )
        }
    }

    @Test
    fun treeBasedKindsDoNotLookUpTheLocalFileSystem() {
        val src = tempDir.resolve("src")
        writeSource(src.resolve("a/A.kt"))
        writeSource(src.resolve("b/B.kt"))
        val expected = listOf("src/a/A.kt", "src/b/B.kt").map(::expectedPath)

        for (parseTreeKind in parseTreeKinds) {
            val configuration = CompilerConfiguration.create(parseTreeKind = parseTreeKind).apply {
                addKotlinSourceRoot(src.toString())
            }
            val disposable = Disposer.newDisposable()
            try {
                val environment = EnvironmentWithRecordingLocalFileSystem(
                    JvmCompilerEnvironmentFactory(configuration, disposable).projectEnvironment
                )
                val sources = collectSources(configuration, environment).allFiles
                assertEquals(expected, sources.map { it.path }, "$parseTreeKind: unexpected collected sources")
                if (parseTreeKind.isPsi) {
                    assertTrue(environment.localFileSystemLookups.isNotEmpty(), "$parseTreeKind: expected a local file system lookup")
                } else {
                    assertEquals(
                        emptyList<String>(),
                        environment.localFileSystemLookups,
                        "$parseTreeKind: the sources must be collected without the local file system",
                    )
                    assertTrue(sources.all { it is KtIoFileSourceFile }, "$parseTreeKind: expected KtIoFileSourceFile sources")
                }
            } finally {
                disposeRootDisposable(disposable)
            }
        }
    }

    private fun collectSourcePaths(roots: List<String>, parseTreeKind: ParseTreeKind): List<String?> =
        collectSourceFiles(roots, parseTreeKind).map { it.path }

    private fun collectSourceFiles(
        roots: List<String>,
        parseTreeKind: ParseTreeKind,
        diagnosticsCollector: BaseDiagnosticsCollector = DiagnosticsCollectorImpl(),
    ): List<KtSourceFile> {
        val configuration = CompilerConfiguration.create(diagnosticsCollector, parseTreeKind = parseTreeKind).apply {
            roots.forEach { addKotlinSourceRoot(it) }
        }
        val disposable = Disposer.newDisposable()
        try {
            val environment = JvmCompilerEnvironmentFactory(configuration, disposable).projectEnvironment
            return collectSources(configuration, environment).allFiles
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    /**
     * The test cannot change its own working directory, so [CollectSourcesPathsTestMain] collects the sources of each of [roots]
     * with [parseTreeKind] in a forked JVM working in [workingDirectory]. Returns the `source\t<path>` and `error\t<diagnostic>`
     * lines it printed for each root, with the paths relative to [workingDirectory].
     *
     * The arguments go through an argument file, as the test classpath can exceed the Windows command line length limit.
     */
    private fun collectSourcesInForkedJvm(
        workingDirectory: Path,
        roots: List<String>,
        parseTreeKind: ParseTreeKind,
    ): Map<String, List<String>> {
        val javaHome = System.getProperty("java.home")
        val javaExecutable = File(javaHome, "bin/java.exe").takeIf(File::exists)
            ?: File(javaHome, "bin/java").takeIf(File::exists)
            ?: error("Can't find 'java' executable in $javaHome")
        val output = Files.createTempFile(tempDir, "forked-jvm", ".txt")
        val errorOutput = Files.createTempFile(tempDir, "forked-jvm", ".err.txt")
        val argumentFile = Files.createTempFile(tempDir, "forked-jvm", ".args.txt")
        val arguments = listOf(
            "-cp", System.getProperty("java.class.path"),
            CollectSourcesPathsTestMain::class.java.name,
            parseTreeKind::class.java.name,
        ) + roots
        // Quoted, as the `java` launcher splits argument files at whitespace and treats backslashes in quotes as escapes
        argumentFile.writeText(arguments.joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" })
        val process = ProcessBuilder(javaExecutable.absolutePath, "@$argumentFile")
            .directory(workingDirectory.toFile())
            .redirectOutput(output.toFile())
            .redirectError(errorOutput.toFile())
            .start()
        val finished = process.waitFor(3, TimeUnit.MINUTES)
        if (!finished) process.destroyForcibly()
        assertTrue(finished, "the forked JVM did not finish in 3 minutes")
        assertEquals(0, process.exitValue()) {
            "the forked JVM failed:\n${output.toFile().readText()}\n${errorOutput.toFile().readText()}"
        }
        return output.toFile().readLines().groupBy(
            keySelector = { it.substringBefore('\t') },
            valueTransform = { FileUtil.toSystemIndependentName(it.substringAfter('\t')) },
        )
    }

    private fun KtSourceFile.readContentsAsText(): String = getContentsAsStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun expectedPath(relativePath: String): String =
        FileUtil.toSystemIndependentName(tempDir.toFile().absoluteFile.normalize().resolve(relativePath).path)

    private fun writeSource(path: Path) {
        path.parent.createDirectories()
        path.writeText("fun f() {}")
    }

    private fun writeSourceWithBom(path: Path, text: String) {
        path.parent.createDirectories()
        Files.write(path, utf8Bom + text.toByteArray(Charsets.UTF_8))
    }
}

/** An environment whose `file`-protocol file system records every lookup, to pin how the sources were collected. */
private class EnvironmentWithRecordingLocalFileSystem(
    delegate: VfsBasedProjectEnvironment,
) : VfsBasedProjectEnvironment(
    delegate.project,
    delegate.knownFileSystems.map { if (it.protocol == StandardFileSystems.FILE_PROTOCOL) RecordingLocalFileSystem(it) else it },
    delegate::getPackagePartProvider,
) {
    val localFileSystemLookups: List<String>
        get() = knownFileSystems.filterIsInstance<RecordingLocalFileSystem>().single().lookups
}

private class RecordingLocalFileSystem(private val delegate: VirtualFileSystem) : DeprecatedVirtualFileSystem() {
    val lookups: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override fun getProtocol(): String = delegate.protocol

    override fun findFileByPath(path: String): VirtualFile? {
        lookups += path
        return delegate.findFileByPath(path)
    }

    override fun refresh(asynchronous: Boolean) {}

    override fun refreshAndFindFileByPath(path: String): VirtualFile? = findFileByPath(path)
}
