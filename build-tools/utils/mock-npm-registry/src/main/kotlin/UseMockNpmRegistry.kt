/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm

import org.junit.jupiter.api.extension.ExtendWith

/**
 * Gives each test its own started [MockNpmRegistry] as a parameter, and stops the registry after the test.
 *
 * ```
 * @UseMockNpmRegistry
 * class FooTest {
 *     @Test
 *     fun installsFromMock(registry: MockNpmRegistry) {
 *         registry.publish("is-odd", "1.0.0")
 *         // ...
 *     }
 * }
 * ```
 *
 * A registry is never shared between tests,
 * so a test sees neither the packages nor the requests of another test,
 * and a `package-lock.json` created by a test only points to that test's registry.
 * All parameters of one test get the same registry.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
@ExtendWith(MockNpmRegistryExtension::class)
annotation class UseMockNpmRegistry
