/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.gradle.utils.parseKotlinVersion

/**
 * The first language version that is deprecated but still supported.
 */
val LanguageVersion.Companion.firstDeprecatedSupported: LanguageVersion
    get() = LanguageVersion.entries.firstOrNull { it.isDeprecated && !it.isUnsupported }
        ?: error("No deprecated-but-supported language version exists")

fun LanguageVersion.toBtaKotlinVersion(): KotlinVersion =
    parseKotlinVersion(versionString)
