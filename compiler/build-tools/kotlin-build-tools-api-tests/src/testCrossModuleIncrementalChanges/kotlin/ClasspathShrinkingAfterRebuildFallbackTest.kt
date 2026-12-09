/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsLines
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertNoCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectedLogLevelForRebuildReason
import org.jetbrains.kotlin.buildtools.tests.compilation.model.DefaultStrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName

@DisplayName("Classpath snapshot shrinking after an incremental attempt falls back to a rebuild")
class ClasspathShrinkingAfterRebuildFallbackTest : BaseCompilationTest() {

    @DefaultStrategyAgnosticCompilationTest
    @DisplayName("The shrunk classpath snapshot saved by the rebuild reflects the lookups of the rebuild")
    @TestMetadata("basic-multimodule-project")
    fun testShrunkClasspathAfterRebuildFallback(strategyConfig: CompilerExecutionStrategyConfiguration) {
        assumeTrue(strategyConfig.second is ExecutionPolicy.InProcess)
        jvmScenario(strategyConfig) {
            val lib = module("basic-multimodule-project/module-1")
            val app = module("basic-multimodule-project/module-2", listOf(lib))

            // Removing it later makes the incremental attempt fall back to a rebuild after the classpath diff
            app.createFile("JavaClass.java", "public class JavaClass {}")
            app.compile { assertNoCompiledSources() }

            lib.createFile("other.kt", "class Other { fun other() = 1 }")
            lib.compile { assertCompiledSources("other.kt") }

            // The classpath diff shrinks against the lookups of the previous build, which do not reference `Other` yet
            app.createFile("useOther.kt", "val o = Other().other()")
            app.deleteFile("JavaClass.java")
            app.compile {
                assertLogContainsLines(
                    expectedLogLevelForRebuildReason(strategyConfig),
                    "Non-incremental compilation will be performed: Untracked Java file is removed"
                )
            }

            // An ABI change of a class that `app` does not reference
            lib.changeFile("baz.kt") { it.replace("fun baz() = 42", "fun baz(): Long = 42") }
            lib.compile { assertCompiledSources("baz.kt") }

            // `Other` is unchanged, but the snapshot saved by the rebuild misses it, so `useOther.kt` is recompiled
            app.compile { assertCompiledSources("useOther.kt") }
        }
    }
}
