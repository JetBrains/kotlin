/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshot
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation.Companion.GRANULARITY
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaV2StrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeKlibSnapshottingIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeWasmIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.isKlibSnapshottingSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinJsStdlibKlibLocation
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinWasmStdlibKlibLocation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.fileSize

class KlibSnapshottingTest : BaseCompilationTest() {
    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("JS stdlib klib is snapshotted at both granularities")
    fun snapshotJsStdlib(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        val fileLevelSnapshot = snapshotJsStdlib(strategyConfig, KlibSnapshotGranularity.FILE_LEVEL)
        val fileMemberLevelSnapshot = snapshotJsStdlib(strategyConfig, KlibSnapshotGranularity.FILE_MEMBER_LEVEL)

        assertTrue(fileLevelSnapshot.klibFileSnapshots.isNotEmpty())
        assertTrue(fileLevelSnapshot.klibFileSnapshots.any { it.packageName == "kotlin" })
        assertEquals(fileLevelSnapshot.klibFileSnapshots, fileMemberLevelSnapshot.klibFileSnapshots) {
            "File snapshots must not depend on the granularity"
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Snapshotting the same klib twice produces equal snapshots")
    fun snapshotIsReproducible(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        for (granularity in KlibSnapshotGranularity.entries) {
            val snapshot1 = snapshotJsStdlib(strategyConfig, granularity)
            val snapshot2 = snapshotJsStdlib(strategyConfig, granularity)
            assertEquals(snapshot1, snapshot2) { "Snapshots differ at $granularity" }
            assertEquals(snapshot1.hashCode(), snapshot2.hashCode()) { "Hash codes differ at $granularity" }
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Saved FILE_LEVEL snapshot is smaller than the FILE_MEMBER_LEVEL one")
    fun saveSnapshot(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        val fileLevelFile = workingDirectory.resolve("file-level.bin")
        val fileMemberLevelFile = workingDirectory.resolve("file-member-level.bin")
        snapshotJsStdlib(strategyConfig, KlibSnapshotGranularity.FILE_LEVEL).saveSnapshot(fileLevelFile)
        snapshotJsStdlib(strategyConfig, KlibSnapshotGranularity.FILE_MEMBER_LEVEL).saveSnapshot(fileMemberLevelFile)

        assertTrue(fileLevelFile.fileSize() > 0)
        assertTrue(fileLevelFile.fileSize() < fileMemberLevelFile.fileSize()) {
            "FILE_LEVEL snapshot (${fileLevelFile.fileSize()} bytes) must be smaller than " +
                    "FILE_MEMBER_LEVEL snapshot (${fileMemberLevelFile.fileSize()} bytes)"
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Implementations before 2.5.20 reject klib snapshotting")
    fun olderImplementationRejectsKlibSnapshotting(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchains = strategyConfig.first
        toolchains.assumeJsIsSupported()
        assumeFalse(toolchains.isKlibSnapshottingSupported())

        val exception = assertThrows<UnsupportedOperationException> {
            toolchains.js.jsKlibSnapshottingOperationBuilder(currentKotlinJsStdlibKlibLocation)
        }
        assertEquals("KlibSnapshottingOperation is available from Kotlin compiler version 2.5.20", exception.message)
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Wasm stdlib klib is snapshotted at both granularities")
    fun snapshotWasmStdlib(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeWasmIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        val fileLevelSnapshot = snapshotWasmStdlib(strategyConfig, KlibSnapshotGranularity.FILE_LEVEL)
        val fileMemberLevelSnapshot = snapshotWasmStdlib(strategyConfig, KlibSnapshotGranularity.FILE_MEMBER_LEVEL)

        assertTrue(fileLevelSnapshot.klibFileSnapshots.isNotEmpty())
        assertTrue(fileLevelSnapshot.klibFileSnapshots.any { it.packageName == "kotlin" })
        assertEquals(fileLevelSnapshot.klibFileSnapshots, fileMemberLevelSnapshot.klibFileSnapshots) {
            "File snapshots must not depend on the granularity"
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Implementations before 2.5.20 reject Wasm klib snapshotting")
    fun olderImplementationRejectsWasmKlibSnapshotting(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchains = strategyConfig.first
        toolchains.assumeWasmIsSupported()
        assumeFalse(toolchains.isKlibSnapshottingSupported())

        val exception = assertThrows<UnsupportedOperationException> {
            toolchains.wasm.wasmKlibSnapshottingOperationBuilder(currentKotlinWasmStdlibKlibLocation)
        }
        assertEquals("KlibSnapshottingOperation is available from Kotlin compiler version 2.5.20", exception.message)
    }

    private fun snapshotWasmStdlib(
        strategyConfig: CompilerExecutionStrategyConfiguration,
        granularity: KlibSnapshotGranularity,
    ): KlibSnapshot {
        val [toolchains, executionPolicy] = strategyConfig
        val operation = toolchains.wasm.wasmKlibSnapshottingOperationBuilder(currentKotlinWasmStdlibKlibLocation)
        operation[GRANULARITY] = granularity
        return toolchains.createBuildSession().use { it.executeOperation(operation.build(), executionPolicy) }
    }

    private fun snapshotJsStdlib(
        strategyConfig: CompilerExecutionStrategyConfiguration,
        granularity: KlibSnapshotGranularity,
    ): KlibSnapshot {
        val [toolchains, executionPolicy] = strategyConfig
        val operation = toolchains.js.jsKlibSnapshottingOperationBuilder(currentKotlinJsStdlibKlibLocation)
        operation[GRANULARITY] = granularity
        return toolchains.createBuildSession().use { it.executeOperation(operation.build(), executionPolicy) }
    }
}
