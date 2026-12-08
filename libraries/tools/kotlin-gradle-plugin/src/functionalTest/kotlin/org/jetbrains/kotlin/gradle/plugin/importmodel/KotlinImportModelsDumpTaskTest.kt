/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.GradleException
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class KotlinImportModelsDumpTaskTest {
    @Test
    fun `does not register the dump task without the internal property`() {
        val project = buildProjectWithJvm { }
        project.evaluate()

        assertNull(project.tasks.findByName("dumpKotlinImportModels"))
    }

    @Test
    fun `registers the dump task when the internal property is set`() {
        val project = buildProjectWithJvm(
            preApplyCode = {
                propertiesExtension.set(
                    PropertiesProvider.PropertyNames.KOTLIN_INTERNAL_DUMP_KOTLIN_IMPORT_MODELS,
                    true,
                )
            },
        )
        project.evaluate()

        val task = project.tasks.findByName("dumpKotlinImportModels")
        assertNotNull(task)
        assertEquals("ide", task.group)
    }

    @OptIn(ExperimentalStdlibApi::class)
    @Test
    fun `long parameter keys fall back to a bounded digest`() {
        // The hex key holds to its boundary: ninety parameter bytes hex-encode into the last
        // key that stays hex, and one byte more falls back to the digest, distinct per
        // parameters
        val boundaryParameters = ByteArray(90)
        val boundaryKey = importModelRequestFileKey("compilationUnit", boundaryParameters)
        assertEquals("compilationUnit-${boundaryParameters.toHexString()}", boundaryKey)

        val overBoundaryParameters = ByteArray(91) { it.toByte() }
        val otherOverBoundaryParameters = ByteArray(91) { (it + 1).toByte() }
        assertEquals(
            "compilationUnit-58d29459b2130a2e151252d408b95e6d",
            importModelRequestFileKey("compilationUnit", overBoundaryParameters),
        )
        assertNotEquals(
            importModelRequestFileKey("compilationUnit", overBoundaryParameters),
            importModelRequestFileKey("compilationUnit", otherOverBoundaryParameters),
        )
        assertEquals("compilationUnit", importModelRequestFileKey("compilationUnit", null))
        // Zero-length bytes count as parameters, so their key keeps the suffix and stays distinct
        assertEquals("compilationUnit-", importModelRequestFileKey("compilationUnit", ByteArray(0)))
    }

    @Test
    fun `wraps dump write failures with the file name`() {
        val project = buildProjectWithJvm(
            preApplyCode = {
                propertiesExtension.set(
                    PropertiesProvider.PropertyNames.KOTLIN_INTERNAL_DUMP_KOTLIN_IMPORT_MODELS,
                    true,
                )
            },
        )
        project.evaluate()
        val task = project.tasks.getByName("dumpKotlinImportModels") as KotlinImportModelsDumpTask

        // A regular file where the dump needs a directory
        val blocker = project.projectDir.toPath() / "blocker"
        blocker.writeText("not a directory")

        val failure = assertFailsWith<GradleException> {
            task.write(blocker / "base.bin") { }
        }
        assertEquals("Failed to write the Kotlin import model dump 'base.bin'", failure.message)
    }
}
