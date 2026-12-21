/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.parallelism

import org.gradle.api.Task
import org.gradle.api.invocation.Gradle
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMMONIZE_CINTEROP_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_WASM_JS_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_WASM_JS_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectCheckerContext
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.InvalidKotlinMaxWorkers
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.plugin.diagnostics.reportOncePerGradleBuild
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsLinkTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsLinkTask
import org.jetbrains.kotlin.gradle.targets.native.internal.CInteropCommonizerTask
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.utils.propertyWithConvention

/**
 * One `*MaxWorkers` value: Gradle property [propertyName] and settings DSL `kotlin { [dslBlock] { [dslName] } }` limit [taskType].
 */
internal data class MaxWorkersOption(
    val taskType: Class<out Task>,
    val toolName: String,
    val dslBlock: String,
    val propertyName: String,
    val dslName: String,
)

/**
 * All `*MaxWorkers` values. Only place that ties task type to Gradle property and settings DSL name.
 */
internal object MaxWorkersSettings {
    val nativeCompile = nativeOption(KotlinNativeCompile::class.java, KOTLIN_NATIVE_COMPILE_MAX_WORKERS, "compileMaxWorkers")
    val nativeLink = nativeOption(KotlinNativeLink::class.java, KOTLIN_NATIVE_LINK_MAX_WORKERS, "linkMaxWorkers")
    val nativeCommonizeCInterop = nativeOption(
        CInteropCommonizerTask::class.java, KOTLIN_NATIVE_COMMONIZE_CINTEROP_MAX_WORKERS, "commonizeCInteropMaxWorkers"
    )

    val jsCompile = jsOption(KotlinJsCompileTask::class.java, KOTLIN_JS_COMPILE_MAX_WORKERS, "compileMaxWorkers")
    val jsLink = jsOption(KotlinJsLinkTask::class.java, KOTLIN_JS_LINK_MAX_WORKERS, "linkMaxWorkers")
    val wasmJsCompile = wasmJsOption(KotlinWasmJsCompileTask::class.java, KOTLIN_WASM_JS_COMPILE_MAX_WORKERS, "compileMaxWorkers")
    val wasmJsLink = wasmJsOption(KotlinWasmJsLinkTask::class.java, KOTLIN_WASM_JS_LINK_MAX_WORKERS, "linkMaxWorkers")

    val all = listOf(nativeCompile, nativeLink, nativeCommonizeCInterop, jsCompile, jsLink, wasmJsCompile, wasmJsLink)

    private fun nativeOption(taskType: Class<out Task>, propertyName: String, dslName: String) =
        MaxWorkersOption(taskType, "Kotlin/Native", "native", propertyName, dslName)

    private fun jsOption(taskType: Class<out Task>, propertyName: String, dslName: String) =
        MaxWorkersOption(taskType, "Kotlin/JS", KotlinWebPlatformType.JS.platformName, propertyName, dslName)

    private fun wasmJsOption(taskType: Class<out Task>, propertyName: String, dslName: String) =
        MaxWorkersOption(taskType, "Kotlin/Wasm JS", KotlinWebPlatformType.WasmJS.platformName, propertyName, dslName)
}

/**
 * Settings DSL max workers, with Gradle property as convention. Registers limit services after settings evaluation.
 * First registration wins, so DSL beats values tasks read from Gradle properties.
 */
internal class SettingsDslMaxWorkers(
    private val objects: ObjectFactory,
    private val providers: ProviderFactory,
    private val gradle: Gradle,
) {
    private class MaxWorkersValue(val option: MaxWorkersOption, val maxWorkers: Property<Int>)

    private val logger = Logging.getLogger(SettingsDslMaxWorkers::class.java)
    private val values = mutableListOf<MaxWorkersValue>()

    init {
        gradle.settingsEvaluated { registerParallelismLimitServices() }
    }

    fun property(option: MaxWorkersOption): Property<Int> {
        val maxWorkers = objects.propertyWithConvention(gradlePropertyValue(option.propertyName))
        values += MaxWorkersValue(option, maxWorkers)
        return maxWorkers
    }

    fun registerParallelismLimitServices() {
        for (value in values) {
            registerIfSet(value.option, value.maxWorkers)
        }
    }

    private fun registerIfSet(option: MaxWorkersOption, maxWorkers: Property<Int>) {
        maxWorkers.finalizeValue()
        if (!maxWorkers.isPresent) return
        val value = maxWorkers.get()
        val gradlePropertyValue = gradlePropertyValue(option.propertyName)
        if (gradlePropertyValue.isPresent && gradlePropertyValue.get() != value) {
            logger.lifecycle(
                "${option.toolName} settings DSL value $value overrides Gradle property " +
                        "${option.propertyName}=${gradlePropertyValue.get()}"
            )
        }
        gradle.registerKotlinParallelismLimitService(option.taskType, value)
    }

    private fun gradlePropertyValue(gradlePropertyName: String): Provider<Int> =
        providers.gradleProperty(gradlePropertyName).map { it.toParallelMaxWorkersOrNull() }
}

/**
 * Reports invalid Gradle property or non-positive settings DSL value of [option].
 */
internal fun KotlinGradleProjectCheckerContext.checkMaxWorkers(
    collector: KotlinToolingDiagnosticsCollector,
    option: MaxWorkersOption,
) {
    val propertyValue = kotlinPropertiesProvider.property(option.propertyName).orNull
    if (propertyValue != null && propertyValue.toParallelMaxWorkersOrNull() == null) {
        val diagnostic = InvalidKotlinMaxWorkers.gradleProperty(option.toolName, option.propertyName, propertyValue)
        collector.reportOncePerGradleBuild(diagnosticsContext, diagnostic, key = "${diagnostic.id}:${option.propertyName}=$propertyValue")
    }

    // Settings DSL is unreadable here, so read the limit service it registered.
    val registeredValue = project.gradle.sharedServices.registrations
        .findByName(parallelismLimitServiceName(option.taskType))
        ?.maxParallelUsages?.orNull
    if (registeredValue != null && registeredValue <= 0) {
        val diagnostic = InvalidKotlinMaxWorkers.settingsDsl(option.toolName, option.dslBlock, option.dslName, registeredValue)
        val key = "${diagnostic.id}:dsl:${option.dslBlock}.${option.dslName}"
        collector.reportOncePerGradleBuild(diagnosticsContext, diagnostic, key = key)
    }
}
