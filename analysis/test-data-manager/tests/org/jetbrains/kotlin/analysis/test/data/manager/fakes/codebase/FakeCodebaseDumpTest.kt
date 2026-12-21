/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.data.manager.fakes.codebase

import org.jetbrains.kotlin.analysis.test.data.manager.fakes.FakeManagedTest
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Test

/** A hand-written managed test whose test data is a directory, like a test which checks dumps of the sources. */
@TestMetadata("testData/codebase")
class FakeCodebaseDumpTest : FakeManagedTest() {
    @Test
    @TestMetadata("dumps")
    fun testDumps() {
    }
}
