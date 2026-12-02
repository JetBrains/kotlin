/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import com.google.gson.Gson
import com.google.gson.JsonObject
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.targets.js.dsl.Distribution.Companion.DIST
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testing.npm.MockNpmRegistry
import org.jetbrains.kotlin.gradle.testing.npm.UseMockNpmRegistry
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInJs
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.reader
import kotlin.test.assertNotNull

@JsGradlePluginTests
@MustRunOnChangesInJs
class KotlinJsLibraryGradlePluginIT : KGPBaseTest() {

    override val defaultBuildOptions = super.defaultBuildOptions.copy(
        jsOptions = BuildOptions.JsOptions(),
    ).disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    @TestMetadata("simple-js-library")
    @DisplayName("simple binary library")
    @GradleTest
    @UseMockNpmRegistry
    fun testSimpleJsBinaryLibrary(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishKgpToolingStubs()
        registry.publish("decamelize", "6.0.0")
        // The npm dependency of kotlinx-datetime.
        registry.publish("@js-joda/core", "3.2.0")
        project("simple-js-library", gradleVersion) {
            useMockNpmRegistry(registry)
            build("build") {
                assertFileInProjectExists("build/$DIST/js/productionLibrary/js-library.js")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/package.json")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/main.js")
                projectPath.resolve("build/$DIST/js/productionLibrary/package.json").reader()
                    .use { Gson().fromJson(it, JsonObject::class.java) }
                    .getAsJsonObject("dependencies")
                    ?.entrySet()?.associate { (k, v) -> k to v.asString }
                    .let { dependencies ->
                        assertNotNull(dependencies?.get("decamelize"), "Direct npm dependency missing in package.json")
                        assertNotNull(dependencies.get("@js-joda/core"), "Transitive npm dependency missing in package.json")
                    }
            }
        }
    }

    @TestMetadata("js-library-with-executable")
    @DisplayName("binary library and executable")
    @GradleTest
    @UseMockNpmRegistry
    fun testJsBinaryLibraryAndExecutable(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishKgpToolingStubs()
        project("js-library-with-executable", gradleVersion) {
            useMockNpmRegistry(registry)
            build("build") {
                assertFileInProjectExists("build/$DIST/js/productionLibrary/js-library.js")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/package.json")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/main.js")
            }
        }
    }

    @TestMetadata("js-library-with-executable-browser-nodejs")
    @DisplayName("binary library and executable both for browser and nodejs")
    @GradleTest
    fun testJsBinaryLibraryAndExecutableForBrowserAndNodejs(gradleVersion: GradleVersion) {
        project("js-library-with-executable-browser-nodejs", gradleVersion) {
            build("build") {
                assertFileInProjectExists("build/$DIST/js/productionLibrary/js-library.js")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/package.json")
                assertFileInProjectExists("build/$DIST/js/productionLibrary/main.js")

                assertFileInProjectExists("build/$DIST/js/productionExecutable/js-library.js")
            }
        }
    }
}
