/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import org.jetbrains.kotlin.arguments.dsl.types.KotlinVersion

/**
 * Gradle-specific settings of a compiler argument exposed as a Gradle option, see 'gradleOptions' in 'GenerateGradleOptions.kt'.
 *
 * @param shouldGenerateDeprecatedKotlinOptions whether the option is also generated into the deprecated 'KotlinOptions' interfaces.
 * Only options which existed before the deprecation of 'KotlinOptions' are generated there, so new options must not set it.
 * @param gradleName the name of the Gradle option if it differs from the name of the compiler argument property
 */
internal class GradleOption(
    val gradleInputType: GradleInputTypes = GradleInputTypes.INPUT,
    val shouldGenerateDeprecatedKotlinOptions: Boolean = false,
    val deprecation: GradleDeprecatedOption? = null,
    val gradleName: String? = null,
)

internal enum class GradleInputTypes(val gradleType: String) {
    INPUT("org.gradle.api.tasks.Input"),
    INTERNAL("org.gradle.api.tasks.Internal")
}

internal class GradleDeprecatedOption(
    val message: String = "This option has no effect and will be removed in a future release.",
    val removeAfter: KotlinVersion,
    val level: DeprecationLevel,
)
