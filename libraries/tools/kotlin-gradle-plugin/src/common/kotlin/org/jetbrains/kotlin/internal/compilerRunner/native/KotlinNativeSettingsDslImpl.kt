/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.internal.compilerRunner.native

import org.gradle.api.invocation.Gradle
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinNativeSettingsDsl
import org.jetbrains.kotlin.gradle.internal.parallelism.MaxWorkersSettings
import org.jetbrains.kotlin.gradle.internal.parallelism.SettingsDslMaxWorkers

/**
 * Backs `kotlin { native { ... } }` of the `org.jetbrains.kotlin.ecosystem` settings plugin.
 * See [SettingsDslMaxWorkers] for how the values limit the tasks.
 */
@ExperimentalKotlinGradlePluginApi
@InternalKotlinGradlePluginApi
class KotlinNativeSettingsDslImpl(
    objects: ObjectFactory,
    providers: ProviderFactory,
    gradle: Gradle,
) : KotlinNativeSettingsDsl {

    private val dslMaxWorkers = SettingsDslMaxWorkers(objects, providers, gradle)

    override val compileMaxWorkers: Property<Int> = dslMaxWorkers.property(MaxWorkersSettings.nativeCompile)
    override val linkMaxWorkers: Property<Int> = dslMaxWorkers.property(MaxWorkersSettings.nativeLink)
    override val commonizeCInteropMaxWorkers: Property<Int> = dslMaxWorkers.property(MaxWorkersSettings.nativeCommonizeCInterop)

    internal fun registerParallelismLimitServices() {
        dslMaxWorkers.registerParallelismLimitServices()
    }
}
