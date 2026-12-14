/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * The incremental compilation approach of a klib-producing test module.
 */
enum class KlibIcMode {
    HISTORY,
    SNAPSHOT,
}

fun KotlinToolchains.isKlibSnapshottingSupported(): Boolean =
    KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 5, 20, "snapshot")

fun KotlinToolchains.assumeKlibSnapshottingIsSupported() {
    assumeTrue(isKlibSnapshottingSupported()) { "KlibSnapshottingOperation is not supported on Kotlin versions before 2.5.20" }
}
