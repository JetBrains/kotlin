/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners.codegen

import org.junit.jupiter.api.Tag

/**
 * Marks the codegen tests that are run with the KMP parse tree in addition to their LightTree counterparts.
 * The annotation excludes a test class from the regular aggregate test suite and adds it to the nightly build,
 * like [FirPsiCodegenTest] does for the PSI mode.
 */
@Tag("FirKmpTreeCodegenTest")
annotation class FirKmpTreeCodegenTest
