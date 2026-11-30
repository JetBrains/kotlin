/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners.codegen

import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_VFS_JVM_DEPENDENCIES_INDEX

/**
 * Runs the light-tree box tests with `-Xuse-nio-jvm-dependencies-index=false`, the fallback to VFS entries.
 */
open class AbstractFirLightTreeBlackBoxCodegenWithVfsIndexTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.useVfsJvmDependenciesIndex()
    }
}

private fun TestConfigurationBuilder.useVfsJvmDependenciesIndex() {
    defaultDirectives {
        +USE_VFS_JVM_DEPENDENCIES_INDEX
    }
}
