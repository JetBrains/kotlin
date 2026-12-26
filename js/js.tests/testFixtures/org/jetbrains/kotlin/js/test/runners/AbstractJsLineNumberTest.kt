/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.handlers.JsLineNumberHandler
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.DONT_RUN_GENERATED_CODE
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.KJS_WITH_FULL_RUNTIME
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.NO_COMMON_FILES
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.model.BinaryArtifactHandler
import org.jetbrains.kotlin.test.model.BinaryArtifacts
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator

abstract class AbstractJsLineNumberTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/lineNumbers/",
    testGroupOutputDirPrefix = "lineNumbers/",
) {
    override val isolatedTestHandlers: List<Constructor<BinaryArtifactHandler<BinaryArtifacts.Js>>>
        get() = super.isolatedTestHandlers + ::JsLineNumberHandler

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            // The line numbers are checked in the JS of a single test.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
            defaultDirectives {
                +KJS_WITH_FULL_RUNTIME
                +NO_COMMON_FILES
                DONT_RUN_GENERATED_CODE with listOf("JS", "JS_IR", "JS_IR_ES6")
            }
        }
    }
}
