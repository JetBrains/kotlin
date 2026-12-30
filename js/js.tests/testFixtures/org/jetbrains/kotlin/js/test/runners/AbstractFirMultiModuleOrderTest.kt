/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.handlers.JsWrongModuleHandler
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.model.BinaryArtifactHandler
import org.jetbrains.kotlin.test.model.BinaryArtifacts
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator

abstract class AbstractFirMultiModuleOrderTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/multiModuleOrder/",
    testGroupOutputDirPrefix = "firMultiModuleOrder/",
) {
    override val isolatedTestHandlers: List<Constructor<BinaryArtifactHandler<BinaryArtifacts.Js>>>
        get() = super.isolatedTestHandlers + ::JsWrongModuleHandler

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            // Every test has several modules, and loads them in a wrong order.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
        }
    }
}
