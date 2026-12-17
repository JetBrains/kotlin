/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.arch

import com.tngtech.archunit.core.domain.JavaModifier
import org.jetbrains.kotlin.gradle.arch.config.kgpClasses
import org.jetbrains.kotlin.gradle.testing.js.KgpTestFramework
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Checks that [KgpTestFramework] lists every test framework of the Kotlin Gradle Plugin.
 *
 * The functional tests use [KgpTestFramework] to check every test framework, see `KotlinJsTestExecutableTest`.
 */
class KotlinJsTestFrameworkArchTest {

    @Test
    fun everyKotlinJsTestFrameworkIsInKgpTestFramework() {
        val implementations = kgpClasses
            .get("org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTestFramework")
            .allSubclasses
            .filter { !it.isInterface && JavaModifier.ABSTRACT !in it.modifiers }
            .map { it.name }

        assertEquals(
            implementations.sorted(),
            KgpTestFramework.entries.map { it.frameworkClassName }.sorted(),
            "Add each test framework to KgpTestFramework, and say whether it runs on Node.js",
        )
    }
}
