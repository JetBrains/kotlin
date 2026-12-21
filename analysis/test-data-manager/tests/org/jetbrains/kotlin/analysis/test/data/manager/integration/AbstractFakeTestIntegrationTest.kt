/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.data.manager.integration

import org.jetbrains.kotlin.analysis.test.data.manager.DiscoveredTest
import org.jetbrains.kotlin.analysis.test.data.manager.TestDataManagerRunner
import org.jetbrains.kotlin.analysis.test.data.manager.fakes.FakeManagedTest
import org.jetbrains.kotlin.analysis.test.data.manager.fakes.runner.FakeRunnerScenario
import org.jetbrains.kotlin.analysis.test.data.manager.filters.unresolvedTestDataPaths
import org.junit.platform.engine.Filter
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.engine.discovery.PackageNameFilter
import org.junit.platform.launcher.LauncherDiscoveryRequest
import org.junit.platform.launcher.TestIdentifier
import org.junit.platform.launcher.TestPlan
import org.junit.platform.launcher.core.LauncherConfig
import org.junit.platform.launcher.core.LauncherFactory

/**
 * Base class for integration tests that use fake test classes.
 *
 * Provides helper methods to discover tests from the fake test package.
 */
internal abstract class AbstractFakeTestIntegrationTest {
    protected fun buildFakeDiscoveryRequest(
        testClassPattern: String? = null,
        testDataPath: String? = null,
        goldenOnly: Boolean = false,
        vararg additionalFilters: Filter<*>,
        candidateClassPattern: String = TestDataManagerRunner.DEFAULT_CANDIDATE_CLASS_PATTERN,
    ): LauncherDiscoveryRequest = TestDataManagerRunner.buildDiscoveryRequest(
        testClassPattern,
        testDataPath?.let(::unresolvedTestDataPaths),
        goldenOnly,
        listOf(DiscoverySelectors.selectPackage(FakeManagedTest::class.java.`package`.name)),
        // Executed by `TestDataManagerRunnerIntegrationTest` only
        PackageNameFilter.excludePackageNames(FakeRunnerScenario::class.java.`package`.name),
        *additionalFilters,
        candidateClassPattern = candidateClassPattern,
    )

    protected fun discoverFakeTestPlan(
        testClassPattern: String? = null,
        testDataPath: String? = null,
        goldenOnly: Boolean = false,
        vararg additionalFilters: Filter<*>,
    ): TestPlan {
        val request = buildFakeDiscoveryRequest(testClassPattern, testDataPath, goldenOnly, *additionalFilters)
        return discoverFakeTestPlan(request)
    }

    protected fun discoverFakeTestPlan(request: LauncherDiscoveryRequest): TestPlan {
        // Fake discovery must not inherit global filters such as test sharding; request filters still apply.
        val config = LauncherConfig.builder()
            .enablePostDiscoveryFilterAutoRegistration(false)
            .build()
        return LauncherFactory.create(config).discover(request)
    }

    protected fun discoverFakeTests(
        testClassPattern: String? = null,
        testDataPath: String? = null,
        goldenOnly: Boolean = false,
        vararg additionalFilters: Filter<*>,
    ): List<DiscoveredTest> {
        val testPlan = discoverFakeTestPlan(testClassPattern, testDataPath, goldenOnly, *additionalFilters)
        return TestDataManagerRunner.discoverTests(testPlan)
    }

    protected fun <T> discoverFakeTests(
        testClassPattern: String? = null,
        testDataPath: String? = null,
        goldenOnly: Boolean = false,
        vararg additionalFilters: Filter<*>,
        transform: (TestIdentifier) -> T,
    ): List<T> {
        val testPlan = discoverFakeTestPlan(testClassPattern, testDataPath, goldenOnly, *additionalFilters)
        return TestDataManagerRunner.discoverTests(testPlan, transform)
    }
}
