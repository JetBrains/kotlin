/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertIsUnpackedMetadataKlib
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertKnmFileCount
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertOutputs
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectFailWithError
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jsProject
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.model.metadataProject
import org.jetbrains.kotlin.buildtools.tests.compilation.model.wasmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.writeText

@DisplayName("Smoke tests for the native image daemon execution policy")
class NativeImageDaemonCompilationSmokeTest : BaseCompilationTest() {
    val nativeImageDistPath: Path = ForTestCompileRuntime.kotlinNativeImageDistForTests().toPath()

    @Test
    @DisplayName("Compiles a module using the native image daemon execution policy")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDaemonPolicyCompilation() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                module.compile {
                    assertOutputs("FooKt.class", "Bar.class", "BazKt.class")
                }
            }
        }
    }

    @Test
    @DisplayName("Compiles a metadata module using the native image daemon execution policy")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDaemonPolicyMetadataCompilation() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            metadataProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                module.compile {
                    assertIsUnpackedMetadataKlib()
                    assertKnmFileCount(expectedCount = 3)
                }
            }
        }
    }

    @Test
    @DisplayName("Compiles and links a JS module using the native image daemon execution policy")
    @TestMetadata("js-ic-basic")
    fun testDaemonPolicyJsCompilation() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jsProject(kotlinToolchains to daemonPolicy) {
                val libModule = module("js-ic-basic-lib")
                val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))

                libModule.compile()
                appModule.compile()
                appModule.link {
                    assertOutputs("js-ic-basic-app.js")
                }
            }
        }
    }

    @Test
    @DisplayName("Compiles and links a Wasm module using the native image daemon execution policy")
    @TestMetadata("js-ic-basic")
    fun testDaemonPolicyWasmCompilation() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            wasmProject(kotlinToolchains to daemonPolicy) {
                val libModule = module("js-ic-basic-lib")
                val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))

                libModule.compile()
                appModule.compile()
                appModule.link {
                    assertOutputs(
                        "js-ic-basic-app.wasm",
                        "js-ic-basic-app.mjs",
                        "js-ic-basic-app.import-object.mjs",
                        "js-ic-basic-app.js-builtins.mjs",
                    )
                }
            }
        }
    }

    @Test
    @DisplayName("Reports compilation errors through the logger using the native image daemon execution policy")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDaemonPolicyCompilationError() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                module.sourcesDirectory.resolve("bar.kt").writeText("aaaa")
                module.compile {
                    expectFailWithError(".*bar\\.kt:1:1 Syntax error: Expecting a top level declaration.*".toRegex())
                }
            }
        }
    }
}
