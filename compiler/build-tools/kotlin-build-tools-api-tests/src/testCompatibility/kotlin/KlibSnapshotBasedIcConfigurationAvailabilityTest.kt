/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaVersionsOnlyCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.isKlibSnapshottingSupported
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path

@DisplayName("The availability of the snapshot-based klib incremental compilation configurations")
class KlibSnapshotBasedIcConfigurationAvailabilityTest : BaseCompilationTest() {

    @DisplayName("Implementations before 2.5.20 reject the JS snapshot-based IC configuration")
    @BtaVersionsOnlyCompilationTest
    fun olderImplementationRejectsJsSnapshotBasedIcConfiguration(kotlinToolchains: KotlinToolchains) {
        kotlinToolchains.assumeJsIsSupported()
        assumeFalse(kotlinToolchains.isKlibSnapshottingSupported())

        val builder = kotlinToolchains.js.jsKlibCompilationOperationBuilder(emptyList(), Path("."))
        val exception = assertThrows<UnsupportedOperationException> {
            builder.snapshotBasedIcConfigurationBuilder(Path("."), SourcesChanges.Unknown, emptyList())
        }
        assertEquals(
            "JsSnapshotBasedIncrementalCompilationConfiguration is available from Kotlin compiler version 2.5.20",
            exception.message,
        )
    }
}
