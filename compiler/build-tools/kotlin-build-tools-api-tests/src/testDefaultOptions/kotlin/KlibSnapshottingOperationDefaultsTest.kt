/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.defaults

import org.jetbrains.kotlin.buildtools.api.BuildOperation
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.buildtools.tests.defaults.BuildOperationDefaultsTest.Companion.DEFAULT_METRICS_COLLECTOR
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class KlibSnapshottingOperationDefaultsTest {
    @Test
    fun testJsDefaultOptions() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val operation = kotlinToolchains.js.jsKlibSnapshottingOperationBuilder(Path("main.klib")).build()
        assertEquals(DEFAULT_METRICS_COLLECTOR, operation[BuildOperation.METRICS_COLLECTOR])
        assertEquals(KlibSnapshotGranularity.FILE_MEMBER_LEVEL, operation[KlibSnapshottingOperation.GRANULARITY])
    }

    @Test
    fun testWasmDefaultOptions() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val operation = kotlinToolchains.wasm.wasmKlibSnapshottingOperationBuilder(Path("main.klib")).build()
        assertEquals(DEFAULT_METRICS_COLLECTOR, operation[BuildOperation.METRICS_COLLECTOR])
        assertEquals(KlibSnapshotGranularity.FILE_MEMBER_LEVEL, operation[KlibSnapshottingOperation.GRANULARITY])
    }
}
