/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MavenComparableVersionTest {
    @Test
    fun compareUnequalLengthAndNestedVersions() {
        val versions = listOf("1-rc1", "1", "1-1", "1-1.1", "1.0.1", "1.1", "2").map(::MavenComparableVersion)
        for ([lower, higher] in versions.zipWithNext()) {
            assertTrue(lower < higher, "$lower < $higher")
            assertTrue(higher > lower, "$higher > $lower")
        }
        assertEquals(0, MavenComparableVersion("1.0.0").compareTo(MavenComparableVersion("1")))
    }
}
