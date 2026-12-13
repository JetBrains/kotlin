/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.scopeProvider

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.fir.test.cases.symbols.AbstractSymbolByFqNameTest
import org.jetbrains.kotlin.analysis.api.fir.test.cases.symbols.SymbolsData
import org.jetbrains.kotlin.analysis.api.scopes.KaScope
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.name
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.utils.printer.prettyPrint
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure

abstract class AbstractScopeTestBase : AbstractSymbolByFqNameTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(ScopeTestDirectives)

    context(_: KaSession)
    protected abstract fun getScope(mainFile: KtFile, testServices: TestServices): KaScope

    context(_: KaSession)
    protected open fun getSymbolsFromScope(scope: KaScope): Sequence<KaDeclarationSymbol> = scope.declarations

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        super.doTestByMainFile(mainFile, mainModule, testServices)

        analyzeForTest(mainFile) {
            val scope = getScope(mainFile, testServices)
            val actualNames = prettyPrint { renderNamesContainedInScope(scope) }
            testServices.assertions.assertEqualsToTestOutputFile(actualNames, extension = ".names.txt")

            testServices.moduleStructure.allDirectives.suppressIf(
                suppressionDirective = ScopeTestDirectives.DO_NOT_REQUIRE_COMPLETE_POSSIBLE_NAMES,
                filter = { it.message?.startsWith(INCOMPLETE_POSSIBLE_NAMES) == true },
            ) {
                checkPossibleNamesContainDeclarationNames(scope, testServices)
            }
        }
    }

    /**
     * The possible names of a scope may contain false positives, but no false negatives: the name of every declaration that the scope
     * contains must be among them, and [KaScope.mayContainName] must be `true` for it.
     *
     * A test with a known violation is marked with [ScopeTestDirectives.DO_NOT_REQUIRE_COMPLETE_POSSIBLE_NAMES] and the ID of the issue,
     * which mutes only this check and fails the test when the check passes.
     */
    private fun checkPossibleNamesContainDeclarationNames(scope: KaScope, testServices: TestServices) {
        val violations = findViolations(scope, scope.callables, scope.getPossibleCallableNames(), "callable") +
                findViolations(scope, scope.classifiers, scope.getPossibleClassifierNames(), "classifier")

        testServices.assertions.assertTrue(violations.isEmpty()) {
            val directiveName = ScopeTestDirectives.DO_NOT_REQUIRE_COMPLETE_POSSIBLE_NAMES.name
            violations.joinToString(
                separator = "\n",
                prefix = "$INCOMPLETE_POSSIBLE_NAMES\n",
                postfix = "\nFor a known issue, add // $directiveName: KT-XXXXX.",
            )
        }
    }

    private fun findViolations(scope: KaScope, symbols: Sequence<KaSymbol>, possibleNames: Set<Name>, kind: String): List<String> {
        val declarationNames = symbols.mapNotNull { it.name }.toSortedSet()

        return buildList {
            val missingNames = declarationNames.filter { it !in possibleNames }
            if (missingNames.isNotEmpty()) {
                add("The possible $kind names of the scope miss the names of its declarations: ${missingNames.joinToString()}")
            }

            val rejectedNames = declarationNames.filter { !scope.mayContainName(it) }
            if (rejectedNames.isNotEmpty()) {
                add("`mayContainName` of the scope is `false` for the names of its ${kind}s: ${rejectedNames.joinToString()}")
            }
        }
    }

    context(_: KaSession)
    override fun collectSymbols(ktFile: KtFile, testServices: TestServices): SymbolsData =
        SymbolsData(getSymbolsFromScope(getScope(ktFile, testServices)).toList())
}

private const val INCOMPLETE_POSSIBLE_NAMES = "The possible names of the scope miss the names of some of its declarations:"

object ScopeTestDirectives : SimpleDirectivesContainer() {
    val DO_NOT_REQUIRE_COMPLETE_POSSIBLE_NAMES by stringDirective(
        description = "The possible names of the scope miss the names of some of its declarations. The value is the YouTrack issue ID.",
    )
}
