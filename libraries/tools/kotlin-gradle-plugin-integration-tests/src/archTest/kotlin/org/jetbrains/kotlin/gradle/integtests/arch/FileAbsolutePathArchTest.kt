/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.integtests.arch

import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.freeze.FreezingArchRule.freeze
import org.jetbrains.kotlin.gradle.integtests.arch.config.kgpIntegrationTestClasses
import kotlin.test.Test

class FileAbsolutePathArchTest {

    @Test
    fun noNewFileAbsolutePathUsages() {
        freeze(
            noClasses()
                .should().callMethod("java.io.File", "getAbsolutePath")
                .orShould().callMethod("java.io.File", "getAbsoluteFile")
                // Also covers the inline kotlin.io.path.absolute() and absolutePathString()
                .orShould().callMethod("java.nio.file.Path", "toAbsolutePath")
                .orShould().callMethod("org.jetbrains.kotlin.gradle.utils.FileUtilsKt", "normalizedAbsolutePath", "java.io.File")
                .because(
                    "they don't resolve symlinks, and on macOS JUnit's @TempDir is under the /var symlink, " +
                        "so these paths don't match the ones Gradle reports. Use Path.toRealPath() instead"
                )
        ).check(kgpIntegrationTestClasses)
    }
}
