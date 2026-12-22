/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl

import org.gradle.api.provider.Property
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi

/**
 * Build-wide max workers of one Kotlin web platform: `kotlin { js { ... } }` or `kotlin { wasmJs { ... } }` in `settings.gradle.kts`.
 * Read once, after `settings.gradle.kts` is evaluated.
 *
 * @since 2.5.20
 */
@ExperimentalKotlinGradlePluginApi
interface KotlinWebMaxParallelWorkersSettings {

    /**
     * Max compile tasks of the platform that run at once. No limit when unset.
     *
     * @since 2.5.20
     */
    val compileMaxWorkers: Property<Int>

    /**
     * Max link tasks of the platform that run at once. No limit when unset.
     *
     * @since 2.5.20
     */
    val linkMaxWorkers: Property<Int>
}
