/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.DelegatingEnvironmentConfiguratorForSeparateKmpCompilation
import org.jetbrains.kotlin.test.services.configuration.JsFirstStageEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JsSecondStageEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.KlibBasedEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.isLeafModuleInMppGraph

class JsFirstStageEnvironmentConfiguratorForSeparateKmpCompilation(
    testServices: TestServices,
) : DelegatingEnvironmentConfiguratorForSeparateKmpCompilation(testServices, ::JsFirstStageEnvironmentConfigurator),
    KlibBasedEnvironmentConfigurator {
    override fun shouldApply(module: TestModule): Boolean {
        return module.isLeafModuleInMppGraph(testServices)
    }
}

class JsSecondStageEnvironmentConfiguratorForSeparateKmpCompilation(
    testServices: TestServices,
) : DelegatingEnvironmentConfiguratorForSeparateKmpCompilation(testServices, ::JsSecondStageEnvironmentConfigurator),
    KlibBasedEnvironmentConfigurator {
    override fun shouldApply(module: TestModule): Boolean {
        return module.isLeafModuleInMppGraph(testServices)
    }
}
