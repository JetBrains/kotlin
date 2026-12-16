/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.js

/**
 * The test frameworks of the Kotlin Gradle Plugin, the implementations of `KotlinJsTestFramework`.
 *
 * `KotlinJsTestFrameworkArchTest` checks that every implementation is listed here.
 *
 * The classes are referenced by name, because most of them are internal to the Kotlin Gradle Plugin.
 *
 * @param frameworkClassName FQN of the framework class.
 */
enum class KgpTestFramework(
    val frameworkClassName: String,
) {
    MOCHA("org.jetbrains.kotlin.gradle.targets.js.testing.mocha.KotlinMocha"),
    KARMA("org.jetbrains.kotlin.gradle.targets.js.testing.karma.KotlinKarma"),
    PLAYWRIGHT("org.jetbrains.kotlin.gradle.targets.js.testing.playwright.KotlinPlaywrightJsTestFramework"),
    WASM_NODE("org.jetbrains.kotlin.gradle.targets.js.testing.KotlinWasmNode"),
    WASM_D8("org.jetbrains.kotlin.gradle.targets.js.testing.KotlinWasmD8"),
    WASMTIME("org.jetbrains.kotlin.gradle.targets.wasm.testing.KotlinWasmtime"),
}
