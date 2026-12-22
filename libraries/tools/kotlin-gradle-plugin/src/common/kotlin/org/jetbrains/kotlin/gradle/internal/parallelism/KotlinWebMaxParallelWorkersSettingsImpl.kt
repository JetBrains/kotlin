/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.parallelism

import org.gradle.api.invocation.Gradle
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinWebMaxParallelWorkersSettings

/**
 * Holds max workers of settings DSL `kotlin { js { ... } }` and `kotlin { wasmJs { ... } }`.
 */
@ExperimentalKotlinGradlePluginApi
@InternalKotlinGradlePluginApi
class KotlinWebMaxParallelWorkersSettingsImpl internal constructor(
    objects: ObjectFactory,
    providers: ProviderFactory,
    gradle: Gradle,
    compile: MaxWorkersOption,
    link: MaxWorkersOption,
) : KotlinWebMaxParallelWorkersSettings {

    private val dslMaxWorkers = SettingsDslMaxWorkers(objects, providers, gradle)

    override val compileMaxWorkers: Property<Int> = dslMaxWorkers.property(compile)
    override val linkMaxWorkers: Property<Int> = dslMaxWorkers.property(link)

    internal fun registerParallelismLimitServices() {
        dslMaxWorkers.registerParallelismLimitServices()
    }

    @InternalKotlinGradlePluginApi
    companion object {
        fun js(objects: ObjectFactory, providers: ProviderFactory, gradle: Gradle) = KotlinWebMaxParallelWorkersSettingsImpl(
            objects, providers, gradle, MaxWorkersSettings.jsCompile, MaxWorkersSettings.jsLink
        )

        fun wasmJs(objects: ObjectFactory, providers: ProviderFactory, gradle: Gradle) = KotlinWebMaxParallelWorkersSettingsImpl(
            objects, providers, gradle, MaxWorkersSettings.wasmJsCompile, MaxWorkersSettings.wasmJsLink
        )
    }
}
