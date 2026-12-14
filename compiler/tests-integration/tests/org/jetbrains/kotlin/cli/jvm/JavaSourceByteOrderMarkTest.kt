/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.test.CompilerTestUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/**
 * A Java source starting with a UTF-8 byte order mark is read the same way by java-direct and by the PSI Java view
 * (`-Xjava-direct=false`, which reads sources through the VFS): the mark is skipped, so the package statement is not lost.
 * The same holds for a `module-info.java` source descriptor.
 */
class JavaSourceByteOrderMarkTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun javaSourceWithByteOrderMarkCompilesTheSameWithAndWithoutJavaDirect() {
        val src = tempDir.resolve("src")
        val pkg = src.resolve("bom/pkg").createDirectories()
        pkg.resolve("Base.java").writeText("package bom.pkg;\npublic class Base { public int baseMethod() { return 1; } }\n")
        // Base is referenced without an import, so it resolves only if Foo is known to be in package bom.pkg
        pkg.resolve("Foo.java").writeBytes(
            UTF8_BOM + "package bom.pkg;\npublic class Foo extends Base { public Base self() { return this; } }\n".toByteArray()
        )
        val main = tempDir.resolve("main.kt")
        main.writeText("import bom.pkg.Foo\n\nfun f(foo: Foo): Int = foo.baseMethod() + foo.self().baseMethod()\n")

        val javaDirect = compile("java-direct", listOf(main, src), "-Xjava-direct")
        val psi = compile("psi", listOf(main, src), "-Xjava-direct=false")
        assertEquals(ExitCode.OK, psi.second) { "unexpected exit code with the PSI Java view:\n${psi.first}" }
        assertEquals(ExitCode.OK, javaDirect.second) { "unexpected exit code with java-direct:\n${javaDirect.first}" }
        assertEquals(psi.first, javaDirect.first, "compiler messages differ between java-direct and the PSI Java view")
    }

    @Test
    fun moduleDescriptorWithByteOrderMarkIsRead() {
        val app = tempDir.resolve("app").createDirectories()
        // The missing module is reported only if the descriptor is read, so a descriptor ignored for its byte order mark fails the test
        val moduleInfo = app.resolve("module-info.java")
        moduleInfo.writeBytes(UTF8_BOM + "module app {\n    requires kotlin.stdlib;\n    requires missing.dependency;\n}\n".toByteArray())
        val main = app.resolve("main.kt")
        main.writeText("package app\n\nfun f() {}\n")

        val [output, exitCode] = CompilerTestUtil.executeCompiler(
            K2JVMCompiler(), listOf(moduleInfo.toString(), main.toString(), "-d", tempDir.resolve("out").toString())
        )
        assertEquals(ExitCode.COMPILATION_ERROR, exitCode, output)
        assertTrue("module missing.dependency cannot be found in the module graph" in output) {
            "expected the missing module of the descriptor to be reported, got:\n$output"
        }
    }

    private fun compile(outDirName: String, sources: List<Path>, javaDirectFlag: String): Pair<String, ExitCode> {
        val outDir = tempDir.resolve(outDirName)
        val args = sources.map { it.toString() } + listOf("-d", outDir.toString(), javaDirectFlag)
        val [output, exitCode] = CompilerTestUtil.executeCompiler(K2JVMCompiler(), args)
        if (exitCode == ExitCode.OK) {
            assertEquals(true, Files.isRegularFile(outDir.resolve("MainKt.class")), "MainKt.class is not produced with $javaDirectFlag")
        }
        return output.replace(outDir.toString(), "\$OUT").replace(tempDir.toString(), "\$TMP") to exitCode
    }

    private companion object {
        val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}
