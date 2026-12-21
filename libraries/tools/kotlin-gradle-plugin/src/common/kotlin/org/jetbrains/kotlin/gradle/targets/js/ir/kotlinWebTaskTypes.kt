/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.gradle.targets.js.ir

import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.CacheableTask
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompilerOptions
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetType
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile
import javax.inject.Inject

// JS, Wasm JS and WASI share Kotlin2JsCompile and KotlinJsIrLink. One subclass per platform lets withType tell them apart.

@CacheableTask
internal abstract class KotlinJsCompileTask @Inject constructor(
    compilerOptions: KotlinJsCompilerOptions,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : Kotlin2JsCompile(compilerOptions, objectFactory, workerExecutor)

@CacheableTask
internal abstract class KotlinWasmJsCompileTask @Inject constructor(
    compilerOptions: KotlinJsCompilerOptions,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : Kotlin2JsCompile(compilerOptions, objectFactory, workerExecutor)

@CacheableTask
internal abstract class KotlinWasmWasiCompileTask @Inject constructor(
    compilerOptions: KotlinJsCompilerOptions,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : Kotlin2JsCompile(compilerOptions, objectFactory, workerExecutor)

@CacheableTask
internal abstract class KotlinJsLinkTask @Inject constructor(
    project: Project,
    target: KotlinPlatformType,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : KotlinJsIrLink(project, target, objectFactory, workerExecutor)

@CacheableTask
internal abstract class KotlinWasmJsLinkTask @Inject constructor(
    project: Project,
    target: KotlinPlatformType,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : KotlinJsIrLink(project, target, objectFactory, workerExecutor)

@CacheableTask
internal abstract class KotlinWasmWasiLinkTask @Inject constructor(
    project: Project,
    target: KotlinPlatformType,
    objectFactory: ObjectFactory,
    workerExecutor: WorkerExecutor,
) : KotlinJsIrLink(project, target, objectFactory, workerExecutor)

internal val KotlinJsIrTarget.compileTaskType: Class<out Kotlin2JsCompile>
    get() = when (wasmTargetType) {
        null -> KotlinJsCompileTask::class.java
        KotlinWasmTargetType.JS -> KotlinWasmJsCompileTask::class.java
        KotlinWasmTargetType.WASI -> KotlinWasmWasiCompileTask::class.java
    }

internal val KotlinJsIrTarget.linkTaskType: Class<out KotlinJsIrLink>
    get() = when (wasmTargetType) {
        null -> KotlinJsLinkTask::class.java
        KotlinWasmTargetType.JS -> KotlinWasmJsLinkTask::class.java
        KotlinWasmTargetType.WASI -> KotlinWasmWasiLinkTask::class.java
    }
