/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("unused")

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.config.nativeBinaryOptions.GCSchedulerType
import org.jetbrains.kotlin.konan.test.blackbox.support.ClassLevelProperty
import org.jetbrains.kotlin.konan.test.blackbox.support.EnforcedProperty
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCaseId
import org.jetbrains.kotlin.konan.test.blackbox.support.TestRunnerType
import org.jetbrains.kotlin.konan.test.blackbox.support.group.PredefinedPaths.KOTLIN_NATIVE_DISTRIBUTION
import org.jetbrains.kotlin.konan.test.blackbox.support.group.PredefinedTestCases
import org.jetbrains.kotlin.konan.test.blackbox.support.group.UsePartialLinkage
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.GCScheduler
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestFactory
import org.jetbrains.kotlin.konan.test.blackbox.support.group.PredefinedTestCase as TC

@Tag("stdlib")
@PredefinedTestCases(
    TC(
        name = "default",
        runnerType = TestRunnerType.DEFAULT,
        freeCompilerArgs = [
            DogfoodedExperimentalFeatures.ENABLE_CONTEXT_PARAMETERS,
            DogfoodedExperimentalFeatures.ENABLE_EXPLICIT_BACKING_FIELDS,
            DogfoodedExperimentalFeatures.ENABLE_NAME_BASED_DESTRUCTURING,
            DogfoodedExperimentalFeatures.ENABLE_COLLECTION_LITERALS,
            DogfoodedExperimentalFeatures.ENABLE_CONTEXT_SENSITIVE_RESOLUTION,
            DogfoodedExperimentalFeatures.ENABLE_EXPLICIT_CONTEXT_ARGUMENTS,
            DogfoodedExperimentalFeatures.ENABLE_COMPANION_BLOCKS,
            DogfoodedExperimentalFeatures.USE_KMP_PARSER,
            DogfoodedExperimentalFeatures.REDUNDANT_CLI_WARNING_SUPPRESSION,
            ENABLE_MPP, STDLIB_IS_A_FRIEND, ENABLE_X_STDLIB_API, ENABLE_X_ENCODING_API,
            ENABLE_X_FOREIGN_API, ENABLE_X_NATIVE_API, ENABLE_OBSOLETE_NATIVE_API, ENABLE_NATIVE_RUNTIME_API,
            ENABLE_OBSOLETE_WORKERS_API, ENABLE_INTERNAL_FOR_KOTLIN_NATIVE, ENABLE_X_UUID_API, ENABLE_X_TIME,
            "-Xcommon-sources=../../libraries/stdlib/common/test/jsCollectionFactories.kt",
            "-Xcommon-sources=../../libraries/stdlib/common/test/testUtils.kt",
            "-Xcommon-sources=../../libraries/stdlib/test/testUtils.kt",
            "-Xcommon-sources=../../libraries/stdlib/test/text/StringEncodingTest.kt",
        ],
        sourceLocations = [
            // We shouldn't use hardcoded paths (the same applies to freeCompilerArgs)
            // https://youtrack.jetbrains.com/issue/KT-85863/Kotlin-Native-rework-stdlib-test-infrastructure
            "../../libraries/stdlib/test/**.kt",
            "../../libraries/stdlib/common/test/**.kt",
            "../../libraries/stdlib/native-wasm/test/**.kt",
            "../../kotlin-native/runtime/test/**.kt"
        ],
        ignoredTests = [DISABLED_STDLIB_TEST]
    )
)
@EnforcedProperty(property = ClassLevelProperty.EXECUTION_TIMEOUT, propertyValue = "10m")
// Stdlib tests rely on `-Xmulti-platform` thus don't work with one-stage mode.
@EnforcedProperty(property = ClassLevelProperty.TEST_MODE, propertyValue = "TWO_STAGE_MULTI_MODULE")
@UsePartialLinkage(UsePartialLinkage.Mode.ERROR)
@MustRunAlways
class StdlibTest : AbstractNativeBlackBoxTest() {

    @BeforeEach
    fun assumeNoAggressiveScheduler() {
        // Aggressive scheduler is too slow for some tests KT-76415.
        // And we don't have an API to disable only a subset of the tests: KT-76524.
        Assumptions.assumeFalse(testRunSettings.get<GCScheduler>().scheduler == GCSchedulerType.AGGRESSIVE)
    }

    @TestFactory
    fun default() = dynamicTestCase(TestCaseId.Named("default"))
}

private const val ENABLE_MPP = "-Xmulti-platform"
internal const val STDLIB_IS_A_FRIEND = "-friend-modules=$KOTLIN_NATIVE_DISTRIBUTION/klib/common/stdlib"
private const val ENABLE_X_STDLIB_API = "-opt-in=kotlin.ExperimentalStdlibApi"
private const val ENABLE_X_ENCODING_API = "-opt-in=kotlin.io.encoding.ExperimentalEncodingApi"
private const val ENABLE_X_UUID_API = "-opt-in=kotlin.uuid.ExperimentalUuidApi"
private const val ENABLE_X_TIME = "-opt-in=kotlin.time.ExperimentalTime"
private const val ENABLE_X_FOREIGN_API = "-opt-in=kotlinx.cinterop.ExperimentalForeignApi"
private const val ENABLE_X_NATIVE_API = "-opt-in=kotlin.experimental.ExperimentalNativeApi"
private const val ENABLE_OBSOLETE_NATIVE_API = "-opt-in=kotlin.native.ObsoleteNativeApi"
private const val ENABLE_NATIVE_RUNTIME_API = "-opt-in=kotlin.native.runtime.NativeRuntimeApi"
private const val ENABLE_OBSOLETE_WORKERS_API = "-opt-in=kotlin.native.concurrent.ObsoleteWorkersApi"
private const val ENABLE_INTERNAL_FOR_KOTLIN_NATIVE = "-opt-in=kotlin.native.internal.InternalForKotlinNative"
private const val DISABLED_STDLIB_TEST = "test.collections.CollectionTest.abstractCollectionToArray"

/**
 * Arguments here must be synchronized with `repo/kotlin-build-helpers/src/dogfoodedExperimentalFeatures.kt`.
 */
private object DogfoodedExperimentalFeatures {
    const val ENABLE_CONTEXT_PARAMETERS = "-Xcontext-parameters"
    const val ENABLE_EXPLICIT_BACKING_FIELDS = "-Xexplicit-backing-fields"
    const val ENABLE_NAME_BASED_DESTRUCTURING = "-Xname-based-destructuring=complete"
    const val ENABLE_COLLECTION_LITERALS = "-Xcollection-literals"
    const val ENABLE_CONTEXT_SENSITIVE_RESOLUTION = "-Xcontext-sensitive-resolution"
    const val ENABLE_EXPLICIT_CONTEXT_ARGUMENTS = "-Xexplicit-context-arguments"
    const val ENABLE_COMPANION_BLOCKS = "-Xcompanion-blocks"
    const val USE_KMP_PARSER = "-Xuse-kmp-parser"

    const val REDUNDANT_CLI_WARNING_SUPPRESSION = "-Xwarning-level=REDUNDANT_CLI_ARG:disabled"
}
