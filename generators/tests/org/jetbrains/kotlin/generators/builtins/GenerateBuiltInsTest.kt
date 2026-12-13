/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.generators.builtins.test

import org.jetbrains.kotlin.generators.builtins.generateBuiltIns.generateBuiltIns
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCoreLibs
import org.jetbrains.kotlin.utils.FileUtilKt
import org.jetbrains.kotlin.utils.StringUtilsKt
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.PrintWriter
import java.io.StringWriter

@MustRunOnChangesInCoreLibs
class GenerateBuiltInsTest {
    @Test
    fun testBuiltInsAreUpToDate() {
        generateBuiltIns { file, generator ->
            val sw = StringWriter()
            PrintWriter(sw).use {
                generator(it).generate()
            }

            val expected = StringUtilsKt.convertLineSeparators(sw.toString().trim())
            val actual = StringUtilsKt.convertLineSeparators(FileUtilKt.loadFile(file).trim())

            Assertions.assertEquals(expected, actual, "To fix this problem you need to regenerate built-ins (run generateBuiltIns.kt)")
        }
    }
}
