/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.build.report.metrics.BuildAttribute
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.TRACK_CONFIGURATION_INPUTS
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogDoesNotContainPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectedLogLevelForRebuildReason
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaV2StrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.LogLevel
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.ScenarioModule
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinStdlibLocation
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.pathString

/**
 * The sources are members of a module patched with `-Xpatch-module` when one of the sources compiled is in a patch path,
 * so an incremental round that compiles only some of the Kotlin sources could compile them in another module.
 */
@OptIn(ExperimentalCompilerArgument::class)
@DisplayName("Incremental compilation with -Xpatch-module")
class JavaModulePatchChangesTest : BaseCompilationTest() {
    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Editing a Kotlin source in the patch path is compiled incrementally (internally tracked)")
    @TestMetadata("ic-scenarios/patch-module")
    fun testEditInPatchPathIsIncrementalInternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module"
            trackedModule(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).editInPatchPathAndAssertIncrementalCompilation(kotlinToolchain, executionPolicy)
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Editing a Kotlin source in the patch path is compiled incrementally (externally tracked)")
    @TestMetadata("ic-scenarios/patch-module")
    fun testEditInPatchPathIsIncrementalExternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module"
            module(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).editInPatchPathAndAssertIncrementalCompilation(kotlinToolchain, executionPolicy)
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Removing the last Kotlin source in the patch path rebuilds and fails the source outside it (internally tracked)")
    @TestMetadata("ic-scenarios/patch-module-last-source-removed")
    fun testRemovingLastPatchedSourceRebuildsInternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module-last-source-removed"
            trackedModule(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).removeLastPatchedSourceAndAssertRebuildFails(kotlinToolchain, executionPolicy)
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Removing the last Kotlin source in the patch path rebuilds and fails the source outside it (externally tracked)")
    @TestMetadata("ic-scenarios/patch-module-last-source-removed")
    fun testRemovingLastPatchedSourceRebuildsExternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module-last-source-removed"
            module(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).removeLastPatchedSourceAndAssertRebuildFails(kotlinToolchain, executionPolicy)
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Adding a Kotlin source outside the patch path recompiles all Kotlin sources (internally tracked)")
    @TestMetadata("ic-scenarios/patch-module")
    fun testAddingSourceOutsidePatchPathRebuildsInternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module"
            trackedModule(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).addSourceOutsidePatchPathAndAssertRebuild(kotlinToolchain, executionPolicy)
        }
    }

    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Adding a Kotlin source outside the patch path recompiles all Kotlin sources (externally tracked)")
    @TestMetadata("ic-scenarios/patch-module")
    fun testAddingSourceOutsidePatchPathRebuildsExternallyTracked(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        jvmScenario(kotlinToolchain, executionPolicy) {
            val moduleName = "ic-scenarios/patch-module"
            module(
                moduleName = moduleName,
                dependencies = listOf(module(LIB_MODULE_NAME)),
                compilationConfigAction = patchModuleConfigAction(moduleName),
                icOptionsConfigAction = trackConfigurationInputs,
            ).addSourceOutsidePatchPathAndAssertRebuild(kotlinToolchain, executionPolicy)
        }
    }

    private fun ScenarioModule.editInPatchPathAndAssertIncrementalCompilation(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        replaceFileWithVersion("patch/lib/internal/A.kt", "modified")
        compile {
            assertLogDoesNotContainPatterns(
                expectedLogLevelForRebuildReason(kotlinToolchain, executionPolicy),
                ".*Non-incremental compilation will be performed.*".toRegex(),
            )
            assertCompiledSources("patch/lib/internal/A.kt")
        }
    }

    private fun ScenarioModule.removeLastPatchedSourceAndAssertRebuildFails(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        deleteFile("patch/lib/internal/A.kt")
        compile {
            expectFail()
            assertLogContainsPatterns(
                expectedLogLevelForRebuildReason(kotlinToolchain, executionPolicy),
                ".*Non-incremental compilation will be performed: ${BuildAttribute.JAVA_MODULE_PATCH_CHANGED.readableString}".toRegex(),
            )
            // C.kt is compiled in the unnamed module, as in a clean build.
            assertLogContainsPatterns(
                LogLevel.ERROR,
                ".*/C\\.kt:\\d+:\\d+ Symbol is declared in module 'lib' which does not export package 'lib\\.internal'.*".toRegex(),
            )
            assertCompiledSources("other/C.kt")
        }
    }

    private fun ScenarioModule.addSourceOutsidePatchPathAndAssertRebuild(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        createPredefinedFile("other/C.kt", "add")
        compile {
            val reason = BuildAttribute.JAVA_MODULE_PATCH_WITH_SOURCES_OUTSIDE.readableString
            assertLogContainsPatterns(
                expectedLogLevelForRebuildReason(kotlinToolchain, executionPolicy),
                ".*Non-incremental compilation will be performed: $reason".toRegex(),
            )
            // C.kt uses lib.internal, which only the members of lib can access.
            assertCompiledSources("patch/lib/internal/A.kt", "patch/lib/internal/B.kt", "other/C.kt")
        }
    }

    /**
     * Patches the module `lib`, which exports no package, with the `patch` directory in the sources of the module [moduleName].
     */
    private fun patchModuleConfigAction(moduleName: String): (JvmCompilationOperation.Builder) -> Unit {
        val libraryDirectory = workingDirectory.resolve(LIB_MODULE_NAME).resolve("build").resolve("output")
        val patchDirectory = workingDirectory.resolve(moduleName).resolve("src").resolve("patch")
        return {
            it.compilerArguments[JvmCompilerArguments.X_MODULE_PATH] = listOf(libraryDirectory, currentKotlinStdlibLocation)
            it.compilerArguments[JvmCompilerArguments.X_ADD_MODULES] = listOf("lib")
            it.compilerArguments[JvmCompilerArguments.X_PATCH_MODULE] = listOf("lib=${patchDirectory.pathString}")
        }
    }

    private val trackConfigurationInputs: (JvmSnapshotBasedIncrementalCompilationConfiguration.Builder) -> Unit = {
        it[TRACK_CONFIGURATION_INPUTS] = true
    }

    private companion object {
        const val LIB_MODULE_NAME = "ic-scenarios/patch-module-lib"
    }
}
