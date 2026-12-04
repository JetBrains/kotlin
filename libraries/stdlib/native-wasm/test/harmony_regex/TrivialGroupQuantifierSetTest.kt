/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.text.harmony_regex

import kotlin.test.ExperimentalKotlinTestApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class TrivialGroupQuantifierSetTest {
    private fun assertGroupValues(regex: Regex, input: String, vararg groupValues: String) {
        val match = regex.matchEntire(input)
        assertNotNull(match, "Failed to match $input against ${regex.pattern}")
        assertEquals(groupValues.size, match.groupValues.size)
        for ([idx, value] in groupValues.withIndex()) {
            @OptIn(ExperimentalKotlinTestApi::class)
            assertEquals(value, match.groupValues[idx]) {
                "Given the input \"$input\" and regex ${regex.pattern}, group $idx's value should be \"$value\""
            }
        }
    }

    @Test
    fun kt92049() {
        val regex = Regex("(a)?a")
        assertGroupValues(regex, "a", "a", "")
    }

    @Test
    fun testRollback() {
        assertGroupValues(Regex("([abc])*bc"), "abc", "abc", "a")
        assertGroupValues(Regex("(([ab])*)+(bbb)"), "aabbb", "aabbb", "", "a", "bbb")
        assertGroupValues(Regex("(([ab]){2})+(bbb)"), "aabbb", "aabbb", "aa", "a", "bbb")
    }

    @Test
    fun testCapture() {
        val regex = Regex("([abc])*d")
        assertGroupValues(regex, "cbaabcbd", "cbaabcbd", "b")
    }

    @Test
    fun testBoundedGroups() {
        val regex = Regex("([abc]){2,}(aa)")
        assertGroupValues(regex, "baaa", "baaa", "a", "aa")
    }
}
