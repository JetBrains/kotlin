/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp

import org.gradle.internal.component.external.model.TestFixturesSupport
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * We copied some internal constants from Gradle API to avoid referencing internal API.
 * This test validates that the copied values are in sync with the original ones, as changes
 * can break KGP. See [KT-91680](https://youtrack.jetbrains.com/issue/KT-91680).
 */
class GradleTestFixturesSupportConstantsTest {

    @Test
    fun kgpConstantsMatchGradleTestFixturesSupport() {
        assertEquals(TestFixturesSupport.TEST_FIXTURES_FEATURE_NAME, TEST_FIXTURES_FEATURE_NAME)
        assertEquals(TestFixturesSupport.TEST_FIXTURE_SOURCESET_NAME, TEST_FIXTURE_SOURCESET_NAME)
    }
}
