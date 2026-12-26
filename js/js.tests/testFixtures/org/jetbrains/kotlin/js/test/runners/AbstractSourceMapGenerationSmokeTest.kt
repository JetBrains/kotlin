/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.GENERATE_SOURCE_MAP
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator

abstract class AbstractSourceMapGenerationSmokeTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/sourcemap/",
    testGroupOutputDirPrefix = "sourcemap/",
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            // The source map is generated for the executable of a single test.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
            defaultDirectives {
                +GENERATE_SOURCE_MAP
            }
        }
    }
}
