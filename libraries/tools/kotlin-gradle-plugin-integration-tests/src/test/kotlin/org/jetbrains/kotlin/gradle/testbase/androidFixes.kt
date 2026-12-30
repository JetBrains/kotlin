/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import java.nio.file.Path
import kotlin.io.path.*

/**
 * Absolute path of the common debug keystore: the value of the `test.fixes.android.debugKeystore` Gradle property.
 */
internal val androidDebugKeystorePath: Path =
    Path("src/test/resources/common/debug.keystore").absolute().normalize()

internal fun Path.applyAndroidTestFixes() {
    assert(androidDebugKeystorePath.exists()) {
        "Common 'debug.keystore' file does not exists in $androidDebugKeystorePath location!"
    }
    // Fallback for builds started outside the runner; runner builds get the property
    // as a command line argument from 'infraGradlePropertyArguments' in testDsl.kt
    resolve("gradle.properties").also { if (!it.exists()) it.createFile() }.append(
        """
        |test.fixes.android.debugKeystore=${androidDebugKeystorePath.invariantSeparatorsPathString}
        |
        """.trimMargin()
    )

    applyPlugin("org.jetbrains.kotlin.test.fixes.android", "org.jetbrains.kotlin:android-test-fixes", "test_fixes_version")
}
