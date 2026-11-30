/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFederation

import org.junit.platform.engine.TestDescriptor
import org.junit.platform.engine.TestTag
import org.junit.platform.engine.support.descriptor.MethodSource
import kotlin.math.absoluteValue

internal class FederatedTest(
    val descriptor: TestDescriptor,
    val source: MethodSource,
) {
    val isSmokeTest: Boolean by lazy { smokeTag in descriptor.tags || isAutoSmokeTest() }

    val isContractTest: Boolean by lazy { contracts.isNotEmpty() }

    val contracts: Set<TestSubset> by lazy {
        descriptor.tags
            .map(TestTag::getName)
            .mapNotNull(::contractSubsetFromTag)
            .filter { it !in selfContracts }
            .toSet()
    }

    /**
     * Selects an approximate percentage of tests using a hash of each test's identity.
     * The same identity gives the same selection for a given percentage.
     * Test templates and factories are selected as a whole, before their children are registered.
     */
    private fun isAutoSmokeTest(): Boolean {
        if (autoSmokeTestPercentage <= 0) return false
        if (autoSmokeTestPercentage >= 100) return true
        var hashCode = source.className.hashCode()
        hashCode = hashCode * 31 + source.methodName.hashCode()
        hashCode = hashCode * 31 + descriptor.uniqueId.toString().hashCode()
        return (hashCode % 100).absoluteValue < autoSmokeTestPercentage
    }
}

private val smokeTag = TestTag.create("smoke")
private val selfContracts = testFederationDomains.map(::contractTestsSubsetOf).toSet()
