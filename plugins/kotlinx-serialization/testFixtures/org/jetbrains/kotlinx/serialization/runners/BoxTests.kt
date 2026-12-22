/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlinx.serialization.runners

import org.jetbrains.kotlin.js.test.runners.AbstractJsTwoStageCodegenBoxTestBase
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.runners.codegen.AbstractFirLightTreeBlackBoxCodegenTest
import org.jetbrains.kotlin.test.runners.codegen.AbstractValhallaBlackBoxSmokeTest
import org.jetbrains.kotlinx.serialization.configureForKotlinxSerialization
import org.jetbrains.kotlinx.serialization.SerializationExpectedCrashSuppressor

open class AbstractSerializationFirLightTreeBlackBoxTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configureForKotlinxSerialization()
        // Allows tests to successfully fail at compile-time. Needed for the pinned bugs tests.
        builder.useFailureSuppressors(::SerializationExpectedCrashSuppressor)

        with(builder) {
            // Necessary because AbstractSerializationFirPsiDiagnosticTest, that runs on the same test data, configures it.
            // Otherwise, the dump would be automatically deleted.
            forTestsMatching("*/firMembers/*") {
                defaultDirectives {
                    +FirDiagnosticsDirectives.FIR_DUMP
                }
            }
        }
    }
}

open class AbstractSerializationJdk11FirLightTreeBoxTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configureForKotlinxSerialization(useJdk11 = true)
    }
}

open class AbstractSerializationValhallaBoxTest : AbstractValhallaBlackBoxSmokeTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configureForKotlinxSerialization()
    }
}

open class AbstractSerializationWithoutRuntimeFirLightTreeBoxTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configureForKotlinxSerialization(noLibraries = true)
    }
}

open class AbstractSerializationJsBoxTest(
    testGroupOutputDirPrefix: String = "codegen/serializationBoxFir/"
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "plugins/kotlinx-serialization/testData/boxIr/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder) {
        super.configure(builder)
        builder.nonGroupingStage {
            configureForKotlinxSerialization(target = TargetBackend.JS_IR)
            // The default serial name of a class is its fully qualified name, which a batch changes.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
        }
    }
}
