/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlinx.jspo.runners

import org.jetbrains.kotlin.js.test.runners.AbstractJsTwoStageCodegenBoxTestBase
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator

abstract class AbstractJsPlainObjectsBoxTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "plugins/js-plain-objects/compiler-plugin/testData/box",
    testGroupOutputDirPrefix = "jsPlainObjectsBox/"
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder) {
        super.configure(builder)
        builder.nonGroupingStage {
            configureForKotlinxJsPlainObjects(addNoFirCompilationErrorsHandler = false) // The base runner adds it.
            // Every test declares external interfaces.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
        }
    }
}
