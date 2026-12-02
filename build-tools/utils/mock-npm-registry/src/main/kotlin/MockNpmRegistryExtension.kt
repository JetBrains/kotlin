/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm

import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.extension.ParameterResolver

/** Implements [UseMockNpmRegistry]. Use the annotation instead of this extension. */
internal class MockNpmRegistryExtension : ParameterResolver {

    override fun supportsParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): Boolean =
        parameterContext.parameter.type == MockNpmRegistry::class.java

    override fun resolveParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): MockNpmRegistry =
        // The context belongs to the test, and its store closes the registry, an AutoCloseable, when the test ends.
        extensionContext.getStore(NAMESPACE).getOrComputeIfAbsent(
            MockNpmRegistry::class.java,
            { MockNpmRegistry.start() },
            MockNpmRegistry::class.java,
        )

    private companion object {
        val NAMESPACE: ExtensionContext.Namespace = ExtensionContext.Namespace.create(MockNpmRegistryExtension::class.java)
    }
}
