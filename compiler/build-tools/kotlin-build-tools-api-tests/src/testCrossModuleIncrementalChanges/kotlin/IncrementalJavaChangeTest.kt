/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration.Companion.PRECISE_JAVA_TRACKING
import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertNoCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectFailWithError
import org.jetbrains.kotlin.buildtools.tests.compilation.model.DefaultStrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName

/**
 * Build-system-agnostic part of the former KGP `IncrementalJavaChangeIT`: cross-module incremental compilation
 * with Java source and ABI changes in a two-module `lib` (depended on by) `app` project.
 */
@DisplayName("Incremental compilation with Java source and ABI changes")
class IncrementalJavaChangeTest : BaseCompilationTest() {
    private val javaClassFile = "src/main/java/bar/JavaClass.java"

    // Pinned explicitly: precise Java tracking is K1-only (KT-57147) and force-disabled on K2,
    // so only the non-precise behavior is covered here.
    private val disablePreciseJavaTracking: (JvmSnapshotBasedIncrementalCompilationConfiguration.Builder) -> Unit = {
        it[PRECISE_JAVA_TRACKING] = false
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("Lib: method signature ABI change in Java class recompiles dependent Kotlin files in app and same module")
    @TestMetadata("incrementalMultiprojectJava")
    fun testAbiChangeInLib_changeMethodSignature(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmScenario(strategyConfig) {
            val lib =
                module("incrementalMultiprojectJava/lib", compileJavaSources = true, icOptionsConfigAction = disablePreciseJavaTracking)
            val app =
                module("incrementalMultiprojectJava/app", dependencies = listOf(lib), icOptionsConfigAction = disablePreciseJavaTracking)

            lib.changeFile(javaClassFile) { it.replace("String getString", "Object getString") }

            lib.compile {
                assertCompiledSources("src/main/kotlin/bar/useJavaClassLib.kt")
            }
            app.compile {
                assertCompiledSources(
                    "src/main/kotlin/foo/JavaClassChild.kt",
                    "src/main/kotlin/foo/useJavaClass.kt",
                )
            }
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("Lib: method body non-ABI change in Java class does not recompile Kotlin files in app")
    @TestMetadata("incrementalMultiprojectJava")
    fun testNonAbiChangeInLib_changeMethodBody(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmScenario(strategyConfig) {
            val lib =
                module("incrementalMultiprojectJava/lib", compileJavaSources = true, icOptionsConfigAction = disablePreciseJavaTracking)
            val app =
                module("incrementalMultiprojectJava/app", dependencies = listOf(lib), icOptionsConfigAction = disablePreciseJavaTracking)

            lib.changeFile(javaClassFile) { it.replace("Hello, World!", "Hello, World!!!!") }

            lib.compile {
                assertCompiledSources("src/main/kotlin/bar/useJavaClassLib.kt")
            }
            app.compile {
                assertNoCompiledSources()
            }
        }
    }

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("Lib: deleting a Java class recompiles the Kotlin file in app that only imports it, and the file fails to compile")
    @TestMetadata("ic-scenarios/imported-java-class-removed")
    fun testAbiChangeInLib_deleteImportedJavaClass(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmScenario(strategyConfig) {
            val lib = module(
                "ic-scenarios/imported-java-class-removed/lib",
                compileJavaSources = true,
                icOptionsConfigAction = disablePreciseJavaTracking,
            )
            val app = module(
                "ic-scenarios/imported-java-class-removed/app",
                dependencies = listOf(lib),
                icOptionsConfigAction = disablePreciseJavaTracking,
            )

            lib.deleteFile("packageInBase/JavaClass.java")

            lib.compile {
                // Without precise Java tracking, a deleted Java source makes the module rebuild non-incrementally.
                // The rebuild clears the output directory, so the class file of the deleted Java class is gone too.
                assertCompiledSources("packageInBase/dummy.kt")
            }
            app.compile {
                expectFailWithError(".*Unresolved reference 'JavaClass'.*".toRegex())
                assertCompiledSources("Usage.kt")
            }
        }
    }
}
