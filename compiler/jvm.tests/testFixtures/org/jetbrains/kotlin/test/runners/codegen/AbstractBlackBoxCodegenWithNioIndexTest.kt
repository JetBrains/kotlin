/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners.codegen

import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_NIO_JVM_DEPENDENCIES_INDEX

/**
 * Runs the light-tree box tests with `-Xuse-nio-jvm-dependencies-index`.
 */
open class AbstractFirLightTreeBlackBoxCodegenWithNioIndexTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.useNioJvmDependenciesIndex()
    }
}

open class AbstractFirLightTreeBlackBoxInlineCodegenWithNioIndexTest : AbstractFirLightTreeBlackBoxInlineCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.useNioJvmDependenciesIndex()
    }
}

private fun TestConfigurationBuilder.useNioJvmDependenciesIndex() {
    defaultDirectives {
        +USE_NIO_JVM_DEPENDENCIES_INDEX
    }
}
