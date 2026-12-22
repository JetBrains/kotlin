/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.jetbrains.kotlin.gradle.generators.compilertypes.generateGradleCompilerTypes
import org.jetbrains.kotlin.gradle.generators.compilertypes.printToString
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GenerateGradleCompilerTypesTest {
    @Test
    fun `generated Gradle compiler types are up to date`() {
        val generatedTypesDir = File(System.getProperty("generatedTypesDir"))
        var checkedFiles = 0
        generateGradleCompilerTypes(generatedTypesDir) { file, fn ->
            assertTrue(file.exists(), "Generated file '$file' is missing. Run './gradlew generateGradleCompilerTypes'")
            assertEquals(
                file.readText().replace("\r\n", "\n"),
                printToString(fn),
                "File '$file' is outdated. Run './gradlew :gradle:generators:gradle-compiler-types:generateGradleCompilerTypes'"
            )
            checkedFiles++
        }
        assertTrue(checkedFiles > 0)
    }
}
