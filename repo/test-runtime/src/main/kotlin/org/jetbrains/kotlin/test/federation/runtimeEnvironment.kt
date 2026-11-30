/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFederation

import org.jetbrains.kotlin.testFederation.TestSubset.AllTests

internal const val TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE_KEY = "test.federation.auto.smoke.test.percentage"
internal const val TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE_ENV_KEY = "TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE"

internal const val TEST_FEDERATION_SUBSETS_KEY = "test.federation.subsets"
internal const val TEST_FEDERATION_SUBSETS_ENV_KEY = "TEST_FEDERATION_SUBSETS"

internal const val TEST_FEDERATION_DOMAINS_KEY = "test.federation.domains"
internal const val TEST_FEDERATION_DOMAINS_ENV_KEY = "TEST_FEDERATION_DOMAINS"

/**
 * Use this property to shrink dynamic variants of your tests unless the `AllTests` subset is requested.
 */
val testFederationAllTestsRequested: Boolean
    get() = AllTests in testFederationSubsets

/**
 * Provides the list of [Domain]s for the test task currently being executed.
 */
val testFederationDomains: Set<Domain> =
    resolve(TEST_FEDERATION_DOMAINS_KEY, TEST_FEDERATION_DOMAINS_ENV_KEY)?.let(Domain::fromArgumentString).orEmpty()

/**
 * Test subsets that have been requested to run
 */
internal val testFederationSubsets: Set<TestSubset> =
    resolve(TEST_FEDERATION_SUBSETS_KEY, TEST_FEDERATION_SUBSETS_ENV_KEY)
        ?.toTestSubsets()
        ?: setOf(AllTests)

internal val autoSmokeTestPercentage: Int = run {
    resolve(TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE_KEY, TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE_ENV_KEY)?.toInt() ?: -1
}

internal fun String.toTestSubsets(): Set<TestSubset> {
    val trimmed = trim()
    return when {
        trimmed.isBlank() -> emptySet()
        else -> trimmed.split(",").map { TestSubset.valueOf(it.trim()) }.toSet()
    }
}

internal fun resolve(key: String, envKey: String): String? =
    System.getProperty(key) ?: System.getenv(envKey)
