/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFederation

import org.jetbrains.kotlin.testFederation.TestSubset.AllTests
import org.jetbrains.kotlin.testFederation.TestSubset.SmokeTests
import org.junit.platform.engine.FilterResult
import org.junit.platform.engine.FilterResult.excluded
import org.junit.platform.engine.FilterResult.included
import org.junit.platform.engine.TestDescriptor
import org.junit.platform.engine.support.descriptor.MethodSource
import org.junit.platform.launcher.PostDiscoveryFilter
import kotlin.jvm.optionals.getOrNull

internal class TestFederationPostDiscoveryFilter : PostDiscoveryFilter {

    override fun apply(descriptor: TestDescriptor): FilterResult {
        val requestedSubsets = testFederationSubsets
        val source = descriptor.source.getOrNull() as? MethodSource ?: return included("Not a method-based test")
        val test = FederatedTest(descriptor, source)

        if (!CurrentTestTask.includesTest(descriptor)) {
            return excluded("Excluded by filters declared in Gradle task")
        }
        TestFederationSubsetsChecker.checkSubsetDeclarations(test)

        if (AllTests in requestedSubsets) {
            return included("Selected by AllTests")
        }
        if (test.isSmokeTest) {
            when {
                SmokeTests in requestedSubsets -> return included("Selected by SmokeTests")
                !test.isContractTest -> return excluded("Not selected smoke test")
            }
        }
        if (test.isContractTest) {
            val matchingContracts = test.contracts.intersect(requestedSubsets)
            return when {
                matchingContracts.isNotEmpty() -> included("Selected by " + matchingContracts.joinToString(", "))
                else -> excluded("Not selected contract test")
            }
        }
        return excluded("Not selected plain test")
    }
}
