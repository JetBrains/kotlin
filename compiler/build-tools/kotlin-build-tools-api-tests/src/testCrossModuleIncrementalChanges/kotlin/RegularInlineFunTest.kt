/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertNoCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.model.DefaultStrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.KlibIcMode
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeKlibSnapshottingIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeWasmIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.Scenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jsScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.wasmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.util.compile
import org.jetbrains.kotlin.buildtools.tests.compilation.util.execute
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName

class RegularInlineFunTest : BaseCompilationTest() {

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("When regular inline function changes, its call site is recompiled")
    @TestMetadata("ic-scenarios/regular-inline-fun/basic-change/lib")
    fun testBasicCase(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmScenario(strategyConfig) {
            val lib = module("ic-scenarios/regular-inline-fun/basic-change/lib")
            val app = module(
                "ic-scenarios/regular-inline-fun/basic-change/app",
                dependencies = listOf(lib),
            )

            app.execute(mainClass = "com.example.ictest.CallSiteKt", exactOutput = "nice data")

            lib.replaceFileWithVersion("com/example/ictest/inlineFun.kt", "changeConstantPool")

            // the recompilation of call site is not necessary yet: constant belongs to the outer class, and it's not copied to the caller
            lib.compile(expectedDirtySet = setOf("com/example/ictest/inlineFun.kt"))
            app.compile(expectedDirtySet = setOf())
            app.execute(mainClass = "com.example.ictest.CallSiteKt", exactOutput = "even nicer data")

            lib.changeFile("com/example/ictest/inlineFun.kt") { it.replace("return item", "return \"bar\"") }
            lib.compile(expectedDirtySet = setOf("com/example/ictest/inlineFun.kt"))
            app.compile(expectedDirtySet = setOf("com/example/ictest/callSite.kt"))
            app.execute(mainClass = "com.example.ictest.CallSiteKt", exactOutput = "bar")

            // and this is different from the second step: now constant belongs to the inline fun itself
            lib.changeFile("com/example/ictest/inlineFun.kt") { it.replace("return \"bar\"", "return \"foo\"") }
            lib.compile(expectedDirtySet = setOf("com/example/ictest/inlineFun.kt"))
            app.compile(expectedDirtySet = setOf("com/example/ictest/callSite.kt"))
            app.execute(mainClass = "com.example.ictest.CallSiteKt", exactOutput = "foo")
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("Recompilation of call site affected by an inline fun in a value class")
    @TestMetadata("ic-scenarios/inline-fun-in-value-class/lib")
    fun testJvmInlineValueClass(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmScenario(strategyConfig) {
            val lib = module("ic-scenarios/inline-fun-in-value-class/lib")
            val app = module(
                "ic-scenarios/inline-fun-in-value-class/app",
                dependencies = listOf(lib),
            )
            app.execute(mainClass = "CallSiteKt", exactOutput = "bar_123")

            lib.replaceFileWithVersion("callable.kt", "changeConstant")

            lib.compile(expectedDirtySet = setOf("callable.kt"))
            app.compile(expectedDirtySet = setOf("callSite.kt"))
            app.execute(mainClass = "CallSiteKt", exactOutput = "foo_bar_123")

            lib.replaceFileWithVersion("callable.kt", "withChainOfInlineFuns")

            lib.compile(expectedDirtySet = setOf("callable.kt"))
            app.compile(expectedDirtySet = setOf("callSite.kt"))
            app.execute(mainClass = "CallSiteKt", exactOutput = "123_bar")

            lib.replaceFileWithVersion("callable.kt", "withChainOfInlineFunsAndNewConstant")

            lib.compile(expectedDirtySet = setOf("callable.kt"))
            app.compile(expectedDirtySet = setOf("callSite.kt"))
            app.execute(mainClass = "CallSiteKt", exactOutput = "123_foo_bar")
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("KT-89077: JS: changing an inline function body in a klib dependency must recompile its call site")
    @TestMetadata("ic-scenarios/regular-inline-fun/basic-change/lib")
    fun testJsInlineFunBodyChangeRecompilesCallSite(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jsScenario(strategyConfig) {
            checkInlineFunBodyChangeRecompilesCallSite()
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("JS: changing an inline function body in a klib dependency must recompile its call site in the snapshot-based mode")
    @TestMetadata("ic-scenarios/regular-inline-fun/basic-change/lib")
    fun testJsInlineFunBodyChangeRecompilesCallSiteInSnapshotMode(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        jsScenario(strategyConfig, KlibIcMode.SNAPSHOT) {
            // TODO(KT-92743): klib snapshots do not cover inline function bodies yet, so the call site is wrongly not recompiled
            checkInlineFunBodyChangeRecompilesCallSite(expectedAppDirtySet = emptySet())
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("KT-89077: Wasm: changing an inline function body in a klib dependency must recompile its call site")
    @TestMetadata("ic-scenarios/regular-inline-fun/basic-change/lib")
    fun testWasmInlineFunBodyChangeRecompilesCallSite(strategyConfig: CompilerExecutionStrategyConfiguration) {
        wasmScenario(strategyConfig) {
            checkInlineFunBodyChangeRecompilesCallSite()
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("Wasm: changing an inline function body in a klib dependency must recompile its call site in the snapshot-based mode")
    @TestMetadata("ic-scenarios/regular-inline-fun/basic-change/lib")
    fun testWasmInlineFunBodyChangeRecompilesCallSiteInSnapshotMode(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeWasmIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        wasmScenario(strategyConfig, KlibIcMode.SNAPSHOT) {
            // TODO(KT-92743): klib snapshots do not cover inline function bodies yet, so the call site is wrongly not recompiled
            checkInlineFunBodyChangeRecompilesCallSite(expectedAppDirtySet = emptySet())
        }
    }

    private fun Scenario<*, *>.checkInlineFunBodyChangeRecompilesCallSite(
        expectedAppDirtySet: Set<String> = setOf("com/example/ictest/callSite.kt"),
    ) {
        val lib = module("ic-scenarios/regular-inline-fun/basic-change/lib")
        val app = module(
            "ic-scenarios/regular-inline-fun/basic-change/app",
            dependencies = listOf(lib),
        )

        lib.changeFile("com/example/ictest/inlineFun.kt") { it.replace("return item", "return \"bar\"") }

        lib.compile {
            assertCompiledSources("com/example/ictest/inlineFun.kt")
        }
        app.compile(expectedDirtySet = expectedAppDirtySet)
    }
}
