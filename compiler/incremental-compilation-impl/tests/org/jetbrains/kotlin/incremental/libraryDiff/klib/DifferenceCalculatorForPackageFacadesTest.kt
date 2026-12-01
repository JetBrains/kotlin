/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JSCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.DifferenceCalculatorForPackageFacade
import org.jetbrains.kotlin.incremental.DifferenceCalculatorForPackageFacades
import org.jetbrains.kotlin.incremental.PackagePartProtoData
import org.jetbrains.kotlin.library.components.metadata
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.metadata.parsePackageFragment
import org.jetbrains.kotlin.metadata.deserialization.NameResolverImpl
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals

class DifferenceCalculatorForPackageFacadesTest {

    @field:TempDir
    lateinit var tmpDir: File

    @Test
    fun testOnePart() {
        val old = packageParts("a.kt" to "fun changed(x: Int) {}\nfun unchanged() {}\nval removed = 0\nprivate fun hidden(x: Int) {}")
        val new = packageParts("a.kt" to "fun changed(x: String) {}\nfun unchanged() {}\ntypealias Added = Int\nprivate fun hidden(x: String) {}")

        val expected = setOf("changed", "removed", "Added")
        assertEquals(expected, DifferenceCalculatorForPackageFacade(old.single(), new.single()).difference().changedMembersNames)
        assertEquals(expected, DifferenceCalculatorForPackageFacades(old, new).difference().changedMembersNames)
    }

    /** A member that moves to another part is not reported. */
    @Test
    fun testMemberMovedToAnotherPart() {
        val difference = DifferenceCalculatorForPackageFacades(
            oldData = packageParts("a.kt" to "fun moved(x: List<String>) {}", "b.kt" to "fun other() {}"),
            newData = packageParts("a.kt" to "fun other() {}", "b.kt" to "fun moved(x: List<String>) {}"),
        ).difference()

        assertEquals(emptySet(), difference.changedMembersNames)
    }

    /**
     * A name is reported if any of its declarations changed:
     *   - `duplicated` is declared in two klibs, and only the second klib's copy changes.
     *   - `overloaded` has different overloads in two parts, and only one of them changes.
     */
    @Test
    fun testDuplicateMembers() {
        val difference = DifferenceCalculatorForPackageFacades(
            oldData = packageParts(
                "a.kt" to "fun duplicated(): Int = 0\nfun overloaded(x: Int) {}\nfun unchanged() {}",
                "b.kt" to "fun overloaded(x: String): Int = 0",
            ) + packageParts("other.kt" to "fun duplicated(): Int = 0"),
            newData = packageParts(
                "a.kt" to "fun duplicated(): Int = 0\nfun overloaded(x: Int) {}\nfun unchanged() {}",
                "b.kt" to "fun overloaded(x: String): String = \"\"",
            ) + packageParts("other.kt" to "fun duplicated(): String = \"\""),
        ).difference()

        assertEquals(setOf("duplicated", "overloaded"), difference.changedMembersNames)
    }

    /** A function and a property with the same name are compared separately. */
    @Test
    fun testMembersOfDifferentKindsWithSameName() {
        val difference = DifferenceCalculatorForPackageFacades(
            oldData = packageParts("a.kt" to "fun name() {}", "b.kt" to "val name: Int = 0"),
            newData = packageParts("a.kt" to "val name: Int = 0", "b.kt" to "fun name(x: Int) {}"),
        ).difference()

        assertEquals(setOf("name"), difference.changedMembersNames)
    }

    /** Compiles the given files of package `com.example` to a klib and returns its package parts, one per file. */
    private fun packageParts(vararg files: Pair<String, String>): List<PackagePartProtoData> {
        val srcDir = Files.createTempDirectory(tmpDir.toPath(), "src").toFile()
        for ([fileName, content] in files) {
            File(srcDir, fileName).writeText("package com.example\n\n$content\n")
        }
        val klib = compileToKlib(srcDir, Files.createTempDirectory(tmpDir.toPath(), "klib").toFile())

        val metadata = KlibLoader { libraryPaths(klib.path) }.load().librariesStdlibFirst.single().metadata
        val packageName = "com.example"
        return metadata.getPackageFragmentNames(packageName).map { fragmentName ->
            val fragment = parsePackageFragment(metadata.getPackageFragment(packageName, fragmentName))
            PackagePartProtoData(fragment.`package`, NameResolverImpl(fragment.strings, fragment.qualifiedNames), FqName(packageName))
        }
    }

    private fun compileToKlib(srcDir: File, outputDir: File, moduleName: String = "test"): File {
        val arguments = K2JSCompilerArguments().apply {
            freeArgs = srcDir.listFiles()!!.map { it.path }.sorted()
            libraries = ForTestCompileRuntime.stdlibJs().absolutePath
            this.outputDir = outputDir.path
            this.moduleName = moduleName
        }
        val messageCollector = MessageCollectorImpl()
        val exitCode = K2JSCompiler().exec(messageCollector, Services.EMPTY, arguments)
        check(exitCode == ExitCode.OK) { "Failed to compile $srcDir to a klib:\n$messageCollector" }

        return File(outputDir, "$moduleName.klib").also { check(it.isFile) { "Klib not found: $it" } }
    }
}
