/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.kotlin.dsl.of
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class NativeSourceRevisionTest {
    @TempDir
    lateinit var root: File
    private val project by lazy { ProjectBuilder.builder().build() }

    private fun revision(known: String? = null) = project.providers.of(NativeSourceRevision::class) {
        parameters.root.set(root)
        parameters.revision.set(known)
    }.get()

    private fun git(vararg args: String): String {
        val process = ProcessBuilder("git", "-c", "user.name=Test", "-c", "user.email=test@example.org",
                "-c", "commit.gpgsign=false", *args).directory(root).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(0, process.waitFor(), text)
        return text.trim()
    }

    private fun source(path: String) = root.resolve("kotlin-native/runtime/src/$path").apply {
        parentFile.mkdirs()
        writeText("original")
    }

    @Test
    fun onlyRuntimeImplementationCanChange() {
        git("init")
        val implementation = source("main/cpp/Runtime.cpp")
        val compilerInterface = source("compiler_interface/cpp/CompilerCInterface.cpp")
        val header = source("main/cpp/Memory.h")
        val kotlin = source("main/kotlin/Runtime.kt")
        git("add", ".")
        git("commit", "-m", "Kotlin release")
        val clean = mapOf("revision" to git("rev-parse", "HEAD"), "clean" to "true")
        assertEquals(clean, revision())
        implementation.appendText("port")
        source("main/cpp/New.cpp")
        assertEquals(clean, revision())

        for (file in listOf(compilerInterface, header, kotlin)) {
            file.appendText("incompatible")
            val modified = revision()
            assertEquals("false", modified["clean"])
            assertEquals("The Kotlin checkout has modified files: ${file.toRelativeString(root)}.", modified["reason"])
            file.writeText("original")
        }
        source("compiler_interface/cpp/New.cpp")
        assertEquals("false", revision()["clean"])
        assertEquals(clean + ("revision" to "2.6.0"), revision("2.6.0"))
    }

    @Test
    fun sourceArchiveHasNoRevision() {
        // An empty repository also hides the Git repository that can contain the temporary directory.
        git("init")
        val unknown = revision()
        assertEquals("unknown", unknown["revision"])
        assertEquals("false", unknown["clean"])
        assertEquals(mapOf("revision" to "2.6.0", "clean" to "true"), revision("2.6.0"))
    }
}
