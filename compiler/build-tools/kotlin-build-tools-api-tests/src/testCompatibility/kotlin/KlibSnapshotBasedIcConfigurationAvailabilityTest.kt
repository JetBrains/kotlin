/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.js.JsSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.api.wasm.WasmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaVersionsOnlyCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeKlibSnapshottingIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeWasmIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.isKlibSnapshottingSupported
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path

@DisplayName("The availability of the snapshot-based klib incremental compilation configurations")
class KlibSnapshotBasedIcConfigurationAvailabilityTest : BaseCompilationTest() {

    @DisplayName("The JS snapshot-based IC configuration is available from 2.5.20")
    @BtaVersionsOnlyCompilationTest
    fun jsSnapshotBasedIcConfigurationIsAvailable(kotlinToolchains: KotlinToolchains) {
        kotlinToolchains.assumeJsIsSupported()
        kotlinToolchains.assumeKlibSnapshottingIsSupported()

        val operationBuilder = kotlinToolchains.js.jsKlibCompilationOperationBuilder(emptyList(), Path("."))
        val icConfiguration = operationBuilder.snapshotBasedIcConfigurationBuilder(Path("."), SourcesChanges.Unknown, emptyList()).build()
        operationBuilder[JsKlibCompilationOperation.INCREMENTAL_COMPILATION] = icConfiguration

        assertInstanceOf<JsSnapshotBasedIncrementalCompilationConfiguration>(
            operationBuilder.build()[JsKlibCompilationOperation.INCREMENTAL_COMPILATION]
        )
    }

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

    @DisplayName("The Wasm snapshot-based IC configuration is available from 2.5.20")
    @BtaVersionsOnlyCompilationTest
    fun wasmSnapshotBasedIcConfigurationIsAvailable(kotlinToolchains: KotlinToolchains) {
        kotlinToolchains.assumeWasmIsSupported()
        kotlinToolchains.assumeKlibSnapshottingIsSupported()

        val operationBuilder = kotlinToolchains.wasm.wasmKlibCompilationOperationBuilder(emptyList(), Path("."))
        val icConfiguration = operationBuilder.snapshotBasedIcConfigurationBuilder(Path("."), SourcesChanges.Unknown, emptyList()).build()
        operationBuilder[WasmKlibCompilationOperation.INCREMENTAL_COMPILATION] = icConfiguration

        assertInstanceOf<WasmSnapshotBasedIncrementalCompilationConfiguration>(
            operationBuilder.build()[WasmKlibCompilationOperation.INCREMENTAL_COMPILATION]
        )
    }

    @DisplayName("Implementations before 2.5.20 reject the Wasm snapshot-based IC configuration")
    @BtaVersionsOnlyCompilationTest
    fun olderImplementationRejectsWasmSnapshotBasedIcConfiguration(kotlinToolchains: KotlinToolchains) {
        kotlinToolchains.assumeWasmIsSupported()
        assumeFalse(kotlinToolchains.isKlibSnapshottingSupported())

        val builder = kotlinToolchains.wasm.wasmKlibCompilationOperationBuilder(emptyList(), Path("."))
        val exception = assertThrows<UnsupportedOperationException> {
            builder.snapshotBasedIcConfigurationBuilder(Path("."), SourcesChanges.Unknown, emptyList())
        }
        assertEquals(
            "WasmSnapshotBasedIncrementalCompilationConfiguration is available from Kotlin compiler version 2.5.20",
            exception.message,
        )
    }
}
