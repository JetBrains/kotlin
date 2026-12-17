/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder

import com.intellij.mock.MockVirtualFileSystem
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.resolution.*
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.io.zipDirAs
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.test.MockLibraryUtil
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.io.path.absolutePathString
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.extension
import kotlin.streams.asSequence

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsSuccessfulCallOf(
    callableId: CallableId,
    additionalCheck: (KaFunctionSymbol) -> Unit = {},
) {
    analyze(this) {
        val attempt = tryResolveCall()
        Assertions.assertInstanceOf(KaSimpleCallResolutionSuccess::class.java, attempt)
        val symbol = attempt?.successful?.function?.symbol
        Assertions.assertInstanceOf(KaNamedFunctionSymbol::class.java, symbol); symbol as KaNamedFunctionSymbol
        Assertions.assertEquals(callableId, symbol.callableId)
        additionalCheck.invoke(symbol)
    }
}

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsCallOf(
    callableId: CallableId,
    additionalCheck: (KaFunctionSymbol) -> Unit = {},
) {
    analyze(this) {
        val attempt = tryResolveCall()
        val symbol = attempt?.single?.function?.symbol
        Assertions.assertInstanceOf(KaNamedFunctionSymbol::class.java, symbol); symbol as KaNamedFunctionSymbol
        Assertions.assertEquals(callableId, symbol.callableId)
        additionalCheck.invoke(symbol)
    }
}

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsUnresolvedCall() {
    analyze(this) {
        Assertions.assertNull(resolveSuccessfulCall(), "The call `$text` must not be resolved")
    }
}

internal fun compileCommonKlib(kLibSourcesRoot: Path, outputParentDirectory: Path): Path {
    val ktFiles = Files.walk(kLibSourcesRoot).use { paths -> paths.asSequence().filter { it.extension == "kt" }.toList() }
    val testKlib = createTempDirectory(outputParentDirectory, "testLibrary").resolve("library.klib")

    val arguments = buildList {
        ktFiles.mapTo(this) { it.absolutePathString() }
        add("-d")
        add(testKlib.absolutePathString())
        add("-cp")
        add(StandardLibrariesPathProviderForKotlinProject.commonStdlibForTests().absolutePath)
    }
    MockLibraryUtil.runMetadataCompiler(arguments)

    return testKlib
}

/**
 * Packs the unpacked [klib] (e.g. from [compileCommonKlib]) into a sibling KLib archive.
 */
internal fun packKlib(klib: Path): Path {
    val packedKlib = klib.resolveSibling("packed.klib")
    klib.zipDirAs(packedKlib)
    return packedKlib
}

/**
 * Creates a symbolic [link] to [target], or skips the test if symbolic links cannot be created (e.g. on Windows without the privilege).
 */
internal fun createSymbolicLinkOrSkip(link: Path, target: Path): Path =
    try {
        link.createSymbolicLinkPointingTo(target)
    } catch (e: IOException) {
        Assumptions.abort("Cannot create a symbolic link: $e")
    } catch (e: UnsupportedOperationException) {
        Assumptions.abort("Cannot create a symbolic link: $e")
    }

internal fun compileToJar(sourceRoot: Path, outputParentDirectory: Path): Path =
    compileToJar(sourceRoot, outputParentDirectory, additionalArguments = emptyList())

internal fun compileToJar(sourceRoot: Path, outputParentDirectory: Path, additionalArguments: List<String>): Path {
    val ktFiles = Files.walk(sourceRoot).use { paths -> paths.asSequence().filter { it.extension == "kt" }.toList() }
    val testJar = createTempDirectory(outputParentDirectory, "testLibrary").resolve("library.jar")

    val arguments = buildList {
        ktFiles.mapTo(this) { it.absolutePathString() }
        add("-d")
        add(testJar.absolutePathString())
        addAll(additionalArguments)
    }
    MockLibraryUtil.runJvmCompiler(arguments)

    return testJar
}

internal fun createDumbVirtualFile(
    project: Project,
    fileName: String,
    text: String,
    fileSystem: VirtualFileSystem = MockVirtualFileSystem(),
): VirtualFile {
    val factory = KtPsiFactory(project, markGenerated = false)
    val ktFile = factory.createFile(fileName, text)

    return object : VirtualFile() {
        override fun getFileSystem(): VirtualFileSystem = fileSystem

        override fun getName(): String = fileName

        override fun getPath(): String = "/$fileName"

        override fun isWritable(): Boolean = false

        override fun isDirectory(): Boolean = false

        override fun isValid(): Boolean = ktFile.isValid

        override fun getParent(): VirtualFile? = null

        override fun getChildren(): Array<VirtualFile> = emptyArray()

        override fun getInputStream(): InputStream {
            error("Not yet implemented")
        }

        override fun getOutputStream(requestor: Any?, newModificationStamp: Long, newTimeStamp: Long): OutputStream {
            error("Not yet implemented")
        }

        override fun contentsToByteArray(): ByteArray = ktFile.text.toByteArray()

        override fun getLength(): Long = ktFile.textLength.toLong()

        private val timeStamp = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)

        override fun getTimeStamp(): Long = timeStamp

        override fun refresh(asynchronous: Boolean, recursive: Boolean, postRunnable: Runnable?) {}
    }
}
