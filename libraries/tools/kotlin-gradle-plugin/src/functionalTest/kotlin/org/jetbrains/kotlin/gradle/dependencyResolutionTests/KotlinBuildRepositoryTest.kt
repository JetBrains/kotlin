/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dependencyResolutionTests

import org.junit.jupiter.api.Tag

/**
 * JUnit tag of the functional tests that resolve Kotlin artifacts from the dev repository.
 * Must match `kotlinBuildRepositoryTag` in the KGP build script.
 */
const val KOTLIN_BUILD_REPOSITORY_TAG = "kotlin-build-repository"

/**
 * Marks a test class that resolves Kotlin artifacts built in this repository,
 * through [kotlinBuildDeps] or `configureRepositoriesForTests()`.
 *
 * Tagged tests run in the `functionalRepositoriesTest` task, after KGP and the modules it requires
 * are published to the local dev Maven repository. `functionalTest` excludes them.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@Tag(KOTLIN_BUILD_REPOSITORY_TAG)
annotation class KotlinBuildRepositoryTest
