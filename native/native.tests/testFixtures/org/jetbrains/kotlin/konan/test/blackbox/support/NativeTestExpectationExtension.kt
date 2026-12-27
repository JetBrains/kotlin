/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support

import org.jetbrains.kotlin.konan.test.blackbox.AbstractNativeBlackBoxTest
import org.jetbrains.kotlin.konan.test.blackbox.AbstractNativeSimpleTest
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.ForcedNoopTestRunner
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.Settings
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.InvocationInterceptor
import org.junit.jupiter.api.extension.InvocationInterceptor.Invocation
import org.junit.jupiter.api.extension.ReflectiveInvocationContext
import java.lang.reflect.Method

internal class NativeTestExpectationExtension : BeforeEachCallback, InvocationInterceptor {
    private val enabled = ProcessLevelProperty.EXPECTED_FAILURES.readValueOrNull() != null

    private val ExtensionContext.settings: Settings
        get() = when (val instance = requiredTestInstances.allInstances.first()) {
            is AbstractNativeBlackBoxTest -> instance.testRunSettings
            is AbstractNativeSimpleTest -> instance.testRunSettings
            else -> error("Expected a Kotlin/Native test instance, got ${instance.javaClass.name}.")
        }

    override fun beforeEach(context: ExtensionContext) {
        if (!enabled) return
        context.settings.get<ClassExpectations>()[context.requiredTestClass, context.requiredTestMethod.name]?.skipIfRequested()
    }

    override fun interceptTestMethod(
        invocation: Invocation<Void>,
        invocationContext: ReflectiveInvocationContext<Method>,
        extensionContext: ExtensionContext,
    ) = run(invocation, extensionContext, extensionContext.requiredTestMethod.name)

    override fun interceptTestTemplateMethod(
        invocation: Invocation<Void>,
        invocationContext: ReflectiveInvocationContext<Method>,
        extensionContext: ExtensionContext,
    ) = run(invocation, extensionContext, extensionContext.requiredTestMethod.name)

    private fun run(invocation: Invocation<Void>, context: ExtensionContext, name: String) {
        if (!enabled) {
            invocation.proceed()
            return
        }
        val settings = context.settings
        val expected = settings.get<ClassExpectations>()[context.requiredTestClass, name]
        if (expected == null) {
            invocation.proceed()
        } else {
            if (expected.action == ExpectedFailures.Action.SKIP) invocation.skip()
            expected.run(settings.get<ForcedNoopTestRunner>().value) { invocation.proceed() }
        }
    }
}
