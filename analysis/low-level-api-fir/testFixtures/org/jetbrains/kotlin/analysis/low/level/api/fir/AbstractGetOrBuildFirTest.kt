/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import com.intellij.psi.util.findParentOfType
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.AnalysisApiServiceRegistrar
import org.jetbrains.kotlin.analysis.low.level.api.fir.AbstractGetOrBuildFirTest.Directives.SKIP_CONTAINMENT_CHECK
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.DiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.diagnostics
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFir
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFirFile
import org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics.fir.psi
import org.jetbrains.kotlin.analysis.low.level.api.fir.services.ErrorResistanceServiceRegistrar
import org.jetbrains.kotlin.analysis.low.level.api.fir.services.FirRenderingOptions
import org.jetbrains.kotlin.analysis.low.level.api.fir.services.firRenderingOptions
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.AnalysisApiFirOutOfContentRootTestConfigurator
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.LLSourceLikeTestConfigurator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirImport
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.psi
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.renderer.FirDeclarationRendererWithFilteredAttributes
import org.jetbrains.kotlin.fir.renderer.FirPackageDirectiveRenderer
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.renderer.FirResolvePhaseRenderer
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhaseRecursively
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.util.OperatorNameConventions

abstract class AbstractGetOrBuildFirTest : AbstractAnalysisApiBasedTest() {
    override fun configureTest(builder: TestConfigurationBuilder) {
        super.configureTest(builder)
        builder.useDirectives(Directives)
    }

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        fun findElement(qualifierIndex: Int?): KtElement? {
            if (qualifierIndex == null && Directives.RESOLVE_SCRIPT in testServices.moduleStructure.allDirectives) {
                return mainFile.script
            }

            val qualifier = if (qualifierIndex != null) "$qualifierIndex" else ""

            val elements = mainModule.ktFiles
                .mapNotNull { file ->
                    testServices.expressionMarkerProvider.getTopmostSelectedElementOfTypeByDirectiveOrNull(
                        file = file,
                        module = mainModule,
                        defaultType = KtElement::class,
                        qualifier = qualifier
                    )
                }

            require(elements.size < 2) {
                val fileNames = elements.joinToString(", ") { it.containingFile.name }
                "Selection with the same qualifier '$qualifier' found in multiple files: $fileNames"
            }

            return elements.firstOrNull() as? KtElement
        }

        val isContainmentCheckActive = SKIP_CONTAINMENT_CHECK !in mainModule.testModule.directives

        val [results, diagnosticsText] = withResolutionFacade(mainModule.ktModule) { resolutionFacade ->
            if (Directives.BODY_RESOLVE_FILES in mainModule.testModule.directives) {
                for (ktFile in mainModule.ktFiles) {
                    ktFile.getOrBuildFirFile(resolutionFacade).lazyResolveToPhaseRecursively(FirResolvePhase.BODY_RESOLVE)
                }
            }

            val elementsToAnalyze = sequence {
                val firstCandidate = findElement(qualifierIndex = null) ?: error("No selected element found")
                yield(firstCandidate)

                var index = 1
                while (true) {
                    val candidate = findElement(index) ?: break
                    yield(candidate)
                    index += 1
                }
            }.toList()

            val renderingOptions = testServices.firRenderingOptions
                .copy(renderKtText = elementsToAnalyze.size > 1)

            val results = mutableListOf<String>()

            for ([index, element] in elementsToAnalyze.withIndex()) {
                val ktFile = element.containingKtFile
                val firFile by lazy { resolutionFacade.getOrBuildFirFile(ktFile) }

                val firElement = intercept(index, mainModule.testModule) { element.getOrBuildFir(resolutionFacade) }

                if (firElement != null && isContainmentCheckActive && shouldPerformContainmentCheck(firElement)) {
                    check(isInside(firElement, firFile))
                }

                results += renderActualFir(
                    fir = firElement,
                    ktElement = element,
                    renderingOptions = renderingOptions,
                    firFiles = mainModule.ktFiles.map { it.getOrBuildFirFile(resolutionFacade) }
                )
            }

            val diagnosticsText = if (Directives.RENDER_DIAGNOSTICS in mainModule.testModule.directives) {
                renderDiagnostics(mainFile, resolutionFacade)
            } else {
                null
            }

            return@withResolutionFacade results to diagnosticsText
        }

        val actual = buildString {
            if (results.size > 1) {
                results.withIndex().joinTo(this, separator = "\n\n=====\n\n") { [index, result] -> "Analysis attempt #$index\n$result" }
            } else {
                append(results.single())
            }

            if (diagnosticsText != null) {
                appendLine()
                appendLine()
                appendLine("DIAGNOSTICS:")
                append(diagnosticsText)
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }

    private fun renderDiagnostics(file: KtFile, resolutionFacade: LLResolutionFacade): String {
        val diagnostics = file.diagnostics(resolutionFacade, DiagnosticCheckerFilter.ONLY_DEFAULT_CHECKERS)
            .filter { !it.isSuppressed }
            .map { it.diagnostic }
            .sortedBy { it.element.startOffset }
            .toList()

        if (diagnostics.isEmpty()) {
            return "<none>"
        }

        return diagnostics.joinToString("\n") { "${it.factoryName}: ${it.psi.text}" }
    }

    // PSI-to-FIR mapper creates some synthetic FIR expression outside the FIR tree.
    private fun shouldPerformContainmentCheck(firElement: FirElement): Boolean {
        return !firElement.isSyntheticStringPlus() && !firElement.isSyntheticBuiltInSuspendCall() && !firElement.isSyntheticUnaryOperator()
    }

    /**
     * Check [org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.FirElementsRecorder.visitLiteralExpression] and
     * [org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.KtToFirMapping.fakeCallForIntLiteralWithUnaryExpression]
     */
    private fun FirElement.isSyntheticUnaryOperator(): Boolean {
        return this is FirLiteralExpression && this.psi?.findParentOfType<KtPrefixExpression>(strict = true) != null ||
                this is FirFunctionCall &&
                calleeReference.name.let { it == OperatorNameConventions.UNARY_PLUS || it == OperatorNameConventions.UNARY_MINUS } &&
                explicitReceiver?.isSyntheticUnaryOperator() == true
    }

    /**
     * Check [org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.KtToFirMapping.checkStringLiteralFolderExpression]
     */
    private fun FirElement.isSyntheticStringPlus(): Boolean {
        return this is FirResolvedNamedReference
                && this.name == OperatorNameConventions.PLUS
                && this.psi is KtOperationReferenceExpression
    }

    /**
     * Check [org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.KtToFirMapping.fakeCallToBuiltInSuspendOrNull]
     */
    private fun FirElement.isSyntheticBuiltInSuspendCall(): Boolean {
        return this is FirFunctionCall
                && calleeReference.name == StandardClassIds.Callables.suspend.callableName
                && arguments.singleOrNull() is FirAnonymousFunctionExpression
    }

    /**
     * Checks whether the found [target] element is inside the [file] that corresponds to the [KtFile].
     */
    private fun isInside(target: FirElement, file: FirFile): Boolean {
        var result = false

        file.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (element == target) {
                    result = true
                } else if (!result) {
                    element.acceptChildren(this)

                    /** Delegated type references are not visited in [FirResolvedTypeRef.acceptChildren] */
                    (element as? FirResolvedTypeRef)?.delegatedTypeRef?.accept(this)
                }
            }
        })

        return result
    }

    protected open fun <T : Any> intercept(index: Int, testModule: TestModule, block: () -> T?): T? {
        return block()
    }

    private object Directives : SimpleDirectivesContainer() {
        val SKIP_CONTAINMENT_CHECK by directive("Do not check that a found child can be accessed from its containing file tree")

        val RESOLVE_SCRIPT by directive("Resolve script instead of selected element")

        val BODY_RESOLVE_FILES by directive("Resolve the main module files to BODY_RESOLVE before analyzing the selected elements")

        val RENDER_DIAGNOSTICS by directive("Render the diagnostics of the main file after all analysis attempts")
    }
}

internal fun renderActualFir(
    fir: FirElement?,
    ktElement: KtElement,
    renderingOptions: FirRenderingOptions,
    firFiles: List<FirFile> = emptyList(),
): String = buildString {
    appendLine("KT element: ${ktElement::class.simpleName}")
    if (renderingOptions.renderKtText) {
        appendLine("KT element text:")
        appendLine(ktElement.text)
    }
    appendLine("FIR element: ${fir?.let { it::class.simpleName }}")
    if (renderingOptions.renderSourceKind)
        appendLine("FIR source kind: ${fir?.source?.kind}")
    if (renderingOptions.renderContainerSource)
        appendLine("FIR container source: ${fir.renderContainerSource()}")
    if (renderingOptions.renderKtFileName)
        appendLine("File name: ${ktElement.containingKtFile.name}")
    appendLine("\nFIR element rendered:")
    appendLine(render(fir).trimEnd())
    for (firFile in firFiles) {
        appendLine("\nFIR FILE:")
        append(render(firFile).trimEnd())
    }
}

private fun render(firElement: FirElement?): String = when (firElement) {
    null -> "null"
    is FirImport -> "import ${firElement.importedFqName}"
    else -> FirRenderer(
        packageDirectiveRenderer = FirPackageDirectiveRenderer(),
        resolvePhaseRenderer = FirResolvePhaseRenderer(),
        declarationRenderer = FirDeclarationRendererWithFilteredAttributes(),
    ).renderElementAsString(firElement)
}

private fun FirElement?.renderContainerSource(): String =
    (this as? FirCallableDeclaration)?.containerSource?.let { "${it::class.simpleName} ${it.presentableString}" } ?: "null"

abstract class AbstractSourceLikeGetOrBuildFirTest : AbstractGetOrBuildFirTest() {
    override val configurator = LLSourceLikeTestConfigurator()
}

abstract class AbstractInterruptingGetOrBuildFirTest : AbstractGetOrBuildFirTest() {
    override fun configureTest(builder: TestConfigurationBuilder) {
        super.configureTest(builder)
        builder.useDirectives(Directives)
    }

    override fun <T : Any> intercept(index: Int, testModule: TestModule, block: () -> T?): T? {
        if (index in testModule.directives[Directives.INTERRUPT_AT]) {
            ErrorResistanceServiceRegistrar.handleInterruption {
                val _ = block()
            }
            return null
        } else {
            return block()
        }
    }

    private object Directives : SimpleDirectivesContainer() {
        val INTERRUPT_AT by valueDirective("DECLARATION_TYPE", parser = Integer::valueOf)
    }
}

abstract class AbstractInterruptingSourceLikeGetOrBuildFirTest : AbstractInterruptingGetOrBuildFirTest() {
    override val configurator = object : LLSourceLikeTestConfigurator() {
        override val serviceRegistrars: List<AnalysisApiServiceRegistrar<TestServices>>
            get() = super.serviceRegistrars + listOf(ErrorResistanceServiceRegistrar)
    }
}

abstract class AbstractOutOfContentRootGetOrBuildFirTest : AbstractGetOrBuildFirTest() {
    override val configurator get() = AnalysisApiFirOutOfContentRootTestConfigurator
}
