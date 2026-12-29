/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.gradle.mpp

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.util.replaceText
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle

@WasmJsGradlePluginTests
@MustRunOnChangesInGradle
class MppDslWasmIT : KGPBaseTest() {

    @GradleTest
    @TestMetadata("new-mpp-wasm-js")
    fun testWasmJs(gradleVersion: GradleVersion) {
        project(
            projectName = "new-mpp-wasm-js",
            gradleVersion = gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            buildGradleKts.replaceText("<JsEngine>", "d8")
            build("build") {
                assertTasksExecuted(":compileKotlinJs")
                assertTasksExecuted(":compileKotlinWasmJs")

                val jsPackages = "build/js/packages/"
                val jsOutput = "$jsPackages/redefined-js-module-name/kotlin/"
                assertFileInProjectExists("$jsOutput/redefined-js-module-name.js")

                val wasmOutput = "build/compileSync/wasmJs/main/productionExecutable/optimized"
                assertFileInProjectExists("$wasmOutput/redefined-wasm-module-name.mjs")
                assertFileInProjectExists("$wasmOutput/redefined-wasm-module-name.wasm")
            }
        }
    }

    // TODO KT-92241: install from MockNpmRegistry instead of the real npm registry. Needs its own Wasm tooling directory, because tooling installed under the shared kotlinUserHome is reused by other tests.
    @GradleTest
    @TestMetadata("new-mpp-wasm-test")
    fun testWasmNodeTest(gradleVersion: GradleVersion) = testWasmTest(gradleVersion, "nodejs", "Node")

    @GradleTest
    @TestMetadata("new-mpp-wasm-test")
    fun testWasmD8Test(gradleVersion: GradleVersion) = testWasmTest(gradleVersion, "d8", "D8")

    private fun testWasmTest(gradleVersion: GradleVersion, engine: String, name: String) {
        project(
            projectName = "new-mpp-wasm-test",
            gradleVersion = gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            buildGradleKts.modify {
                it.replace("<JsEngine>", engine)
            }
            buildAndFail(":wasmJs${name}Test") {
                assertTasksExecuted(":compileKotlinWasmJs")
                assertTasksAreNotInTaskGraph(":compileTestDevelopmentExecutableKotlinWasmJsOptimize")
                assertTasksFailed(":wasmJs${name}Test")
                assertTestResults(
                    projectPath.resolve(
                        if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_3)) "TEST-${engine}.xml" else "Gradle93-TEST-${engine}.xml"
                    ),
                    "wasmJs${name}Test"
                )
            }
        }
    }
}
