/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import org.jetbrains.kotlin.analysis.api.projectStructure.copyOrigin
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFirFile
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.AnalysisApiFirCustomScriptDefinitionTestConfigurator
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.LLSourceLikeTestConfigurator
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.analysis.test.framework.test.configurators.AnalysisApiTestConfigurator
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.FirResolvedImport
import org.jetbrains.kotlin.fir.declarations.FirTowerDataContext
import org.jetbrains.kotlin.fir.renderer.FirDeclarationRendererWithSpecificAttributes
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.renderer.FirResolvePhaseRenderer
import org.jetbrains.kotlin.fir.scopes.*
import org.jetbrains.kotlin.fir.scopes.impl.*
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhaseRecursively
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.renderReadableWithFqNames
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.types.SmartcastStability

abstract class AbstractContextCollectorTest : AbstractAnalysisApiBasedTest() {
    private object Directives : SimpleDirectivesContainer() {
        val RENDER_RESOLVED_FILE by directive(
            "Resolve the file after the contexts are collected, and render it to the '.resolved.txt' test output file"
        )
    }

    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives, ContextCollectorConsistencyChecker.Directives)

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        // In `IGNORE_SELF` mode, the copy passes see the original file's declarations as the first two passes left them.
        // Sessions aren't cached strongly, so hold the original FIR file, and with it its session, until the copy passes are done.
        // Otherwise, a GC in between could collect them, and the copy passes would see the original file rebuilt and unresolved.
        val resolutionFacade = mainModule.ktModule.getResolutionFacade(mainFile.project)
        val originalFirFile = mainFile.getOrBuildFirFile(resolutionFacade)

        performTestByMainFile(
            mainFile, originalFirFile, resolutionFacade, testServices, testPrefixes = emptyList(), useBodyElement = false,
        )
        performTestByMainFile(
            mainFile, originalFirFile, resolutionFacade, testServices, testPrefixes = listOf("body"), useBodyElement = true,
        )

        val fakeFile = createFileCopy(mainFile)
        val fakeFirFile = fakeFile.getOrBuildFirFile(resolutionFacade)

        performTestByMainFile(
            fakeFile, fakeFirFile, resolutionFacade, testServices, testPrefixes = listOf("copy"), useBodyElement = false,
        )
        performTestByMainFile(
            fakeFile, fakeFirFile, resolutionFacade, testServices, testPrefixes = listOf("copy", "body.copy"), useBodyElement = true,
        )

        check(mainFile.getOrBuildFirFile(resolutionFacade) === originalFirFile) { "The original FIR file must not be rebuilt" }

        if (Directives.RENDER_RESOLVED_FILE in mainModule.testModule.directives) {
            originalFirFile.lazyResolveToPhaseRecursively(FirResolvePhase.BODY_RESOLVE)
            testServices.assertions.assertEqualsToTestOutputFile(renderFirFile(originalFirFile), testPrefixes = listOf("resolved"))
        }

        // Resolves the whole file, so it goes after the passes that render the original file
        ContextCollectorConsistencyChecker.assertConsistency(
            ContextCollectorConsistencyChecker.findInconsistencies(mainFile, resolutionFacade),
            testServices.moduleStructure.allDirectives,
            testServices.assertions,
        )
    }

    private fun createFileCopy(file: KtFile): KtFile {
        val fakeFile = file.copy() as KtFile

        assert(fakeFile.copyOrigin == file)
        assert(!fakeFile.isPhysical)
        assert(!fakeFile.viewProvider.isEventSystemEnabled)

        return fakeFile
    }

    private fun performTestByMainFile(
        mainFile: KtFile,
        firFile: FirFile,
        resolutionFacade: LLResolutionFacade,
        testServices: TestServices,
        testPrefixes: List<String>,
        useBodyElement: Boolean
    ) {
        val targetElement = testServices.expressionMarkerProvider
            .getBottommostSelectedElementOfType(mainFile, KtElement::class)

        val elementContext = ContextCollector.process(resolutionFacade, firFile, targetElement, useBodyElement)
            ?: error("Context not found for element $targetElement")

        val actualText = buildString {
            ElementContextRenderer.render(elementContext, this)
            appendLine()
            append(renderFirFile(firFile))
        }

        testServices.assertions.assertEqualsToTestOutputFile(actualText, testPrefixes = testPrefixes)
    }

    private fun renderFirFile(firFile: FirFile): String {
        val firRenderer = FirRenderer(
            resolvePhaseRenderer = FirResolvePhaseRenderer(),
            declarationRenderer = FirDeclarationRendererWithSpecificAttributes(["PartialBodyAnalysisStateKey"]),
        )

        return firRenderer.renderElementAsString(firFile, trim = true)
    }
}

internal object ElementContextRenderer {
    fun render(context: ContextCollector.Context, builder: StringBuilder) = with(builder) {
        renderTowerDataContext(context.towerDataContext)
        renderExpressionStability(context.expressionStability)
        renderSmartCasts(context.smartCasts)
    }

    private fun StringBuilder.renderTowerDataContext(towerDataContext: FirTowerDataContext) {
        appendBlock("Tower Data Context:") {
            for ([index, towerDataElement] in towerDataContext.towerDataElements.withIndex()) {
                appendBlock("Element $index") {
                    for (scope in towerDataElement.scope?.flatten().orEmpty()) {
                        appendBlock("Scope: " + scope.javaClass.simpleName) {
                            renderScope(scope)
                        }
                    }

                    towerDataElement.implicitReceiver?.let { implicitReceiver ->
                        appendBlock("Implicit receiver:") {
                            appendSymbol(implicitReceiver.boundSymbol as FirBasedSymbol<*>).appendLine()

                            appendBlock {
                                append("Type: ").appendType(implicitReceiver.type).appendLine()
                            }
                        }
                    }

                    towerDataElement.contextParameterGroup?.takeIf { it.isNotEmpty() }?.let { contextParameterValues ->
                        appendBlock("Context parameters:") {
                            for (contextParameterValue in contextParameterValues) {
                                appendSymbol(contextParameterValue.boundSymbol).appendLine()
                                appendBlock {
                                    append("Type: ").appendType(contextParameterValue.type).appendLine()
                                }
                            }
                        }
                    }

                    towerDataElement.staticScopeOwnerSymbol?.let { staticScopeOwnerSymbol ->
                        append("Static scope owner symbol: ").appendSymbol(staticScopeOwnerSymbol).appendLine()
                    }
                }
            }
        }
    }

    private fun StringBuilder.renderScope(scope: FirScope) {
        when (scope) {
            is FirDefaultSimpleImportingScope, is FirDefaultStarImportingScope -> {
                // Skip to avoid fixing default imports in an unrelated test
            }
            is FirPackageMemberScope -> {
                // Skip as the scope can be huge
            }
            is FirAbstractSimpleImportingScope -> {
                for (import in scope.simpleImports.flatMap { it.value }) {
                    renderImport(import)
                }
            }
            is FirAbstractStarImportingScope -> {
                for (import in scope.starImports) {
                    renderImport(import)
                }
            }
            is FirContainingNamesAwareScope -> {
                val classifierNames = scope.getClassifierNames().sorted()
                val callableNames = scope.getCallableNames().sorted()

                fun <T : FirBasedSymbol<*>> appendDeclarations(title: String, names: List<Name>, collector: (Name, (T) -> Unit) -> Unit) {
                    collect(names, collector).takeIf { it.isNotEmpty() }?.let { classifiers ->
                        appendBlock(title) {
                            classifiers.forEach { appendSymbol(it).appendLine() }
                        }
                    }
                }

                appendDeclarations("Classifiers:", classifierNames, scope::processClassifiersByName)
                appendDeclarations("Functions", callableNames, scope::processFunctionsByName)
                appendDeclarations("Properties:", callableNames, scope::processPropertiesByName)
            }
            else -> {
                throw IllegalArgumentException("Unexpected scope type: " + scope.javaClass.name)
            }
        }
    }

    private fun <T> collect(names: List<Name>, collector: (Name, (T) -> Unit) -> Unit): List<T> {
        return buildList {
            for (name in names) {
                collector(name) { add(it) }
            }
        }
    }

    private fun StringBuilder.renderImport(import: FirResolvedImport) {
        val name = import.importedName ?: SpecialNames.NO_NAME_PROVIDED

        appendBlock("Import name:" + name.asString()) {
            import.importedFqName?.let { importedFqName ->
                append("Qualified name: ").append(importedFqName.asString()).appendLine()
            }

            append("Is all under: ").append(import.isAllUnder).appendLine()

            import.aliasName?.let { aliasName ->
                append("Alias: ").append(aliasName.asString()).appendLine()
            }
        }
    }

    private fun StringBuilder.renderSmartCasts(smartCasts: List<ContextCollector.SmartCast>) {
        if (smartCasts.isEmpty()) {
            return
        }

        appendBlock("Smart Casts:") {
            for (smartCast in smartCasts) {
                appendSymbol(smartCast.realVariable.symbol).appendLine()
                append("Stability: ").append(smartCast.stability).appendLine()

                appendBlock("Types:") {
                    for (type in smartCast.upperTypes) {
                        appendType(type).appendLine()
                    }
                }
            }
        }
    }

    private fun StringBuilder.renderExpressionStability(stability: SmartcastStability?) {
        if (stability == null) {
            return
        }

        append("Expression Stability: ").append(stability).appendLine()
    }

    private fun StringBuilder.appendBlock(title: String? = null, block: StringBuilder.() -> Unit): StringBuilder {
        if (title != null) {
            appendLine(title)
        }

        val nestedText = StringBuilder().apply(block).toString().trim()

        if (nestedText.isNotBlank()) {
            for (line in nestedText.lineSequence()) {
                appendIndent().appendLine(line)
            }
        }

        return this
    }

    private fun StringBuilder.appendSymbol(symbol: FirBasedSymbol<*>): StringBuilder {
        val renderer = FirRenderer(
            annotationRenderer = null,
            bodyRenderer = null,
            classMemberRenderer = null,
            contractRenderer = null
        )

        val type = symbol.javaClass.simpleName
        val text = renderer.renderElementAsString(symbol.fir, trim = true)
        return append(type).append(' ').append(text)
    }

    private fun StringBuilder.appendType(type: ConeKotlinType): StringBuilder {
        return append(type.renderReadableWithFqNames())
    }

    private fun StringBuilder.appendIndent(): StringBuilder {
        append("    ")
        return this
    }
}

private fun FirScope.flatten(): List<FirScope> {
    return when (this) {
        is FirCompositeScope -> scopes.flatMap { it.flatten() }
        is FirNameAwareCompositeScope -> scopes.flatMap { it.flatten() }
        else -> listOf(this)
    }
}

abstract class AbstractContextCollectorSourceTest : AbstractContextCollectorTest() {
    override val configurator: AnalysisApiTestConfigurator = LLSourceLikeTestConfigurator()
}

abstract class AbstractContextCollectorScriptTest : AbstractContextCollectorTest() {
    override val configurator: AnalysisApiTestConfigurator =
        AnalysisApiFirCustomScriptDefinitionTestConfigurator(analyseInDependentSession = false)
}
