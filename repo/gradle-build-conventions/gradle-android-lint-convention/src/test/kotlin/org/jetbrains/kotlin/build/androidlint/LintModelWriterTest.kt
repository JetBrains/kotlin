/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.androidlint

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LintModelWriterTest {
    @TempDir
    lateinit var tempDir: File

    private fun write(
        sources: List<File> = emptyList(),
        classes: List<File> = emptyList(),
        classpath: List<File> = emptyList(),
        javaSourceLevel: String = "8",
        projectDirectory: File = tempDir.resolve("project"),
    ): File {
        val modelDir = tempDir.resolve("model")
        LintModelWriter.write(modelDir, projectDirectory, sources, classes, classpath, javaSourceLevel)
        return modelDir
    }

    @Test
    fun `writes all model files`() {
        val modelDir = write()

        assertEquals(
            setOf("main.xml", "module.xml", "main-artifact-libraries.xml", "main-artifact-dependencies.xml"),
            modelDir.list()!!.toSet(),
        )
    }

    @Test
    fun `only existing source and class directories are listed`() {
        val existingSources = tempDir.resolve("src").apply { mkdirs() }
        val missingSources = tempDir.resolve("missing-src")
        val existingClasses = tempDir.resolve("classes").apply { mkdirs() }

        val variant = write(
            sources = listOf(existingSources, missingSources),
            classes = listOf(existingClasses),
        ).resolve("main.xml").readText()

        assertTrue("javaDirectories=\"${existingSources.absolutePath}\"" in variant, variant)
        assertFalse(missingSources.absolutePath in variant, variant)
        assertTrue("classOutputs=\"${existingClasses.absolutePath}\"" in variant, variant)
    }

    @Test
    fun `classpath entries are registered as libraries and dependencies`() {
        val jars = listOf(tempDir.resolve("a.jar"), tempDir.resolve("b.jar"))

        val modelDir = write(classpath = jars)
        val libraries = modelDir.resolve("main-artifact-libraries.xml").readText()
        val dependencies = modelDir.resolve("main-artifact-dependencies.xml").readText()

        for (jar in jars) {
            assertTrue("jars=\"${jar.absolutePath}\"" in libraries, libraries)
            assertTrue("__local_aars__:${jar.absolutePath}:unspecified@jar" in dependencies, dependencies)
        }
        // Each jar is listed in both the `compile` and the `package` sections
        assertEquals(4, Regex("<dependency\\b").findAll(dependencies).count())
    }

    @Test
    fun `special characters are escaped`() {
        val weirdDir = tempDir.resolve("a&b<c>\"d\"")

        val modelDir = write(projectDirectory = weirdDir, classpath = listOf(weirdDir.resolve("lib.jar")))

        for (file in modelDir.listFiles()!!) {
            val text = file.readText()
            assertFalse("a&b" in text, "${file.name} contains unescaped '&':\n$text")
            assertFalse("<c>" in text, "${file.name} contains unescaped '<' or '>':\n$text")
        }
        assertTrue("a&amp;b&lt;c&gt;&quot;d&quot;" in modelDir.resolve("module.xml").readText())
    }

    @Test
    fun `java source level is written into the module`() {
        val module = write(javaSourceLevel = "17").resolve("module.xml").readText()

        assertTrue("javaSourceLevel=\"17\"" in module, module)
    }

    @Test
    fun `baseline and config are written into lint options only when provided`() {
        val without = write().resolve("module.xml").readText()
        assertFalse("baselineFile=" in without, without)
        assertFalse("lintConfig=" in without, without)

        val baseline = tempDir.resolve("lint-baseline.xml")
        val config = tempDir.resolve("lint.xml")
        LintModelWriter.write(
            tempDir.resolve("model-with-options"), tempDir, emptyList(), emptyList(), emptyList(), "8",
            baselineFile = baseline, lintConfigFile = config,
        )
        val with = tempDir.resolve("model-with-options").resolve("module.xml").readText()
        assertTrue("baselineFile=\"${baseline.absolutePath}\"" in with, with)
        assertTrue("lintConfig=\"${config.absolutePath}\"" in with, with)
    }
}
