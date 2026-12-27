/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("PackageDirectoryMismatch")

package org.jetbrains.kotlin.build.project.tests

import ProjectTestsExtension
import TestSemaphoreService
import hasCustomSdkUnderTest
import nativeTestTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.registerIfAbsent
import setNativeTestOptimizationMode

private const val nativeTests = ":native:native.tests"
private const val boxTests = "$nativeTests:codegen-box"

private class SdkTestGroup(val task: String, val tag: String, val mode: String? = null, val module: String = nativeTests)

private val smoke = listOf(
    SdkTestGroup("customSdkSmokeDebugTest", "custom-sdk-smoke", "DEBUG"),
    SdkTestGroup("customSdkSmokeOptTest", "custom-sdk-smoke", "OPT"),
)
private val stdlib = listOf(
    SdkTestGroup("customSdkStdlibTest", "stdlib"),
    SdkTestGroup("customSdkKotlinTestLibraryTest", "kotlin-test"),
)
private val box = listOf(
    SdkTestGroup("customSdkBoxDebugTest", "codegen-box", "DEBUG", boxTests),
    SdkTestGroup("customSdkBoxOptTest", "codegen-box", "OPT", boxTests),
)
private val other = listOf(
    SdkTestGroup("customSdkGcTest", "gc"),
    SdkTestGroup("customSdkStandaloneTest", "standalone"),
    SdkTestGroup("customSdkCInteropTest", "cinterop"),
)

private val Project.sdkTestSuite: String get() = providers.gradleProperty("customSdk.testSuite").getOrElse("smoke")

private fun sdkTestGroups(suite: String): List<SdkTestGroup> = when (suite) {
    "smoke" -> smoke
    "stdlib" -> stdlib
    "box" -> box
    "full" -> smoke + stdlib + box + other
    else -> throw GradleException("Unknown -PcustomSdk.testSuite=$suite. Choose smoke, stdlib, box or full.")
}

/** Registers the parts of `customSdkTest` that run in this project. */
fun ProjectTestsExtension.registerCustomSdkTestGroups(configureLibraryTest: Test.() -> Unit = {}) {
    if (!project.hasCustomSdkUnderTest) return
    val suite = project.sdkTestSuite
    val results = project.project(":kotlin-native").isolated.projectDirectory.dir("build/test-results/customSdkTest/$suite")
    // The tests can share a single device.
    val semaphore = project.gradle.sharedServices.registerIfAbsent("customSdkTest", TestSemaphoreService::class) {
        maxParallelUsages.set(1)
    }
    for (group in sdkTestGroups(suite).filter { it.module == project.path }) {
        nativeTestTask(group.task, group.tag, allowParallelExecution = group !in smoke) {
            usesService(semaphore)
            group.mode?.let { setNativeTestOptimizationMode(it) }
            if (group in stdlib) configureLibraryTest()
            reports.junitXml.outputLocation.set(results.dir(group.task))
        }
    }
}

fun Project.registerCustomSdkTest() {
    tasks.register("customSdkTest") {
        group = "verification"
        description = "Tests -Pkn.customSdk=<directory> with -PcustomSdk.testSuite=smoke|stdlib|box|full."
        if (hasCustomSdkUnderTest) {
            dependsOn(sdkTestGroups(sdkTestSuite).map { "${it.module}:${it.task}" })
        } else {
            doLast { throw GradleException("Specify -Pkn.customSdk=<directory> for customSdkTest.") }
        }
    }
}
