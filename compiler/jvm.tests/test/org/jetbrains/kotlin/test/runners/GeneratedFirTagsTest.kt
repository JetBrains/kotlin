/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners

import org.jetbrains.kotlin.analysis.test.data.manager.TEST_DATA_MANAGER_OPTIONS_MODE
import org.jetbrains.kotlin.test.services.KotlinTestInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.Isolated
import java.io.File

/**
 * Checks which test data files the diagnostic tests write the `GENERATED_FIR_TAGS` footer to in `updateTestData`.
 *
 * The mode of the test data manager is a system property, so no other test may run meanwhile.
 */
@Isolated
class GeneratedFirTagsTest {
    @TempDir
    lateinit var tempDir: File

    private val previousMode: String? = System.getProperty(TEST_DATA_MANAGER_OPTIONS_MODE)

    @AfterEach
    fun tearDown() {
        if (previousMode != null) {
            System.setProperty(TEST_DATA_MANAGER_OPTIONS_MODE, previousMode)
        } else {
            System.clearProperty(TEST_DATA_MANAGER_OPTIONS_MODE)
        }
    }

    @Test
    fun `the golden test writes the footer only into its test data`() {
        val testData = write("test.kt", GOLDEN)
        val disabled = write("test.disabled.kt", DISABLED)
        val ll = write("test.ll.kt", GOLDEN)

        update(AbstractPhasedJvmDiagnosticLightTreeTest(), testData)

        assertEquals(GOLDEN.withFooter(FOOTER), testData.readText().trimEnd())
        assertEquals(DISABLED, disabled.readText())
        assertEquals(GOLDEN, ll.readText())
    }

    @Test
    fun `a variant takes the footer of the test data it falls back to`() {
        val goldenWithOtherFooter = GOLDEN.withFooter(OTHER_FOOTER)
        val testData = write("test.kt", goldenWithOtherFooter)
        val disabled = write("test.disabled.kt", DISABLED.withFooter(FOOTER))
        val ll = write("test.ll.kt", GOLDEN)

        update(object : AbstractFirLightTreeDiagnosticsWithLanguageFeatureDisabledTest() {}, testData)

        assertEquals(goldenWithOtherFooter, testData.readText())
        assertEquals(DISABLED.withFooter(OTHER_FOOTER), disabled.readText().trimEnd())
        assertEquals(GOLDEN, ll.readText())
    }

    private fun write(name: String, content: String): File = tempDir.resolve(name).apply { writeText(content) }

    private fun update(test: AbstractKotlinCompilerTest, testData: File) {
        System.setProperty(TEST_DATA_MANAGER_OPTIONS_MODE, "update")
        test.initTestInfo(KotlinTestInfo(className = javaClass.name, methodName = "update", tags = emptySet()))
        test.runTest(testData.path)
    }

    private fun String.withFooter(footer: String): String = "$this\n\n$footer"

    private companion object {
        const val FOOTER = "/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration */"
        const val OTHER_FOOTER = "/* GENERATED_FIR_TAGS: classDeclaration */"

        const val GOLDEN = """
            // RUN_PIPELINE_TILL: FRONTEND
            // LANGUAGE_FEATURE_TOGGLED: ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms

            <!INLINE_CLASS_DEPRECATED_ERROR!>inline<!> class IC(val i: Int)
        """.trimIndent()

        const val DISABLED = """
            // RUN_PIPELINE_TILL: CODEGEN
            // LANGUAGE_FEATURE_TOGGLED: ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms

            <!INLINE_CLASS_DEPRECATED!>inline<!> class IC(val i: Int)
        """.trimIndent()
    }
}
