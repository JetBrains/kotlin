/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.arguments

import org.jetbrains.kotlin.config.splitHonorQuotes
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

// The test copied from `community/platform/util/testSrc/com/intellij/util/text/StringUtilTest.java` in the intellij repo.
class SplitHonorQuotesTest {
    @Test
    fun testSplitHonorQuotes() {
        // Merge separators
        check(
            setOf("aaa", "bbb", "ccc"),
            splitHonorQuotes("aaa bbb   ccc ", ' ')
        )

        // Support different quotes
        check(
            setOf("'aaa'", "\"bbb\""),
            splitHonorQuotes("'aaa' \"bbb\"", ' ')
        )

        // Ignore separators inside quotes
        check(
            setOf("'a aa'", "\"bb b\""),
            splitHonorQuotes("'a aa' \"bb b\"", ' ')
        )

        // Ignore other quotes inside quotes
        check(
            setOf("'a\" aa'", "\"bb 'b\""),
            splitHonorQuotes("'a\" aa' \"bb 'b\"", ' ')
        )

        // Escape quotes
        check(
            setOf("'a \\'aa'", "\"bb\\\" b\""),
            splitHonorQuotes("'a \\'aa' \"bb\\\" b\"", ' ')
        )

        // Unescape escaped quotes
        check(
            setOf("'a aa\\\\'", "\"bb b\\\\\""),
            splitHonorQuotes("'a aa\\\\' \"bb b\\\\\"", ' ')
        )

        // Escape unescaped quotes
        check(
            setOf("'a \\\\\\'aa'", "\"bb \\\\\\\"b\""),
            splitHonorQuotes("'a \\\\\\'aa' \"bb \\\\\\\"b\"", ' ')
        )
    }

    private fun check(expectedValues: Set<String>, actualValues: Collection<String>) {
        Assertions.assertEquals(expectedValues, actualValues.toSet())
    }
}
