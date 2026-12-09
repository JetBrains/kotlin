/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFederation

import org.jetbrains.kotlin.testFederation.TestSubset.SmokeTests

internal object TestFederationSubsetsChecker {

    fun checkSubsetDeclarations(test: FederatedTest) {
        val subsetsContainingThisTest = buildSet {
            if (test.isSmokeTest) add(SmokeTests)
            if (test.isContractTest) addAll(test.contracts)
        }
        val subsetsDeclaredInGradle = CurrentTestTask.declaredSubsets

        val undeclaredSubsets = subsetsContainingThisTest - subsetsDeclaredInGradle

        check(undeclaredSubsets.isEmpty()) {
            buildString {
                appendLine(
                    """
                |Undeclared test subsets for task '${CurrentTestTask.path}'
                ${undeclaredSubsets.joinToString("\n") { "|- $it" }}
                |
                |DETAILS
                |-------
                |The test '${test.source.className}.${test.source.methodName}'
                |belongs to $subsetsContainingThisTest
                |but the test task declares only $subsetsDeclaredInGradle
                |
                |HOW TO FIX
                |----------
                |testFederation {
                ${undeclaredSubsets.joinToString("\n") { "|    " + it.gradleDeclaration() }}
                |}
                """.trimMargin()
                )
            }
        }
    }

    private fun TestSubset.gradleDeclaration(): String =
        when (this) {
            SmokeTests -> "smokeTests()"
            else -> {
                val domain = domainPerContractSubset.getValue(this)
                "contractTestsFor(${domain.name})"
            }
        }

    private val domainPerContractSubset = Domain.entries.associateBy(::contractTestsSubsetOf)
}
