/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.scopeProvider

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.*
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.renderFrontendIndependentKClassNameOf
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.stringRepresentation
import org.jetbrains.kotlin.analysis.api.renderer.base.annotations.KaRendererAnnotationsFilter
import org.jetbrains.kotlin.analysis.api.renderer.declarations.impl.KaDeclarationRendererForSource
import org.jetbrains.kotlin.analysis.api.renderer.declarations.modifiers.renderers.KaRendererKeywordFilter
import org.jetbrains.kotlin.analysis.api.renderer.render
import org.jetbrains.kotlin.analysis.api.renderer.types.impl.KaTypeRendererForSource
import org.jetbrains.kotlin.analysis.api.renderer.types.renderers.KaErrorTypeRenderer
import org.jetbrains.kotlin.analysis.api.scopes.KaScope
import org.jetbrains.kotlin.analysis.api.scopes.KaScopeLike
import org.jetbrains.kotlin.analysis.api.session.useSiteSession
import org.jetbrains.kotlin.analysis.api.symbols.KaDebugRenderer
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaPackageSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter
import org.jetbrains.kotlin.analysis.utils.printer.prettyPrint
import org.jetbrains.kotlin.name.Name
import kotlin.test.assertEquals

internal object TestScopeRenderer {
    context(session: KaSession)
    fun renderForTests(
        scopeContext: KaScopeContext,
        printer: PrettyPrinter,
        printPretty: Boolean = false,
        fullyPrintScope: (KaScopeKind) -> Boolean,
    ) {
        with(printer) {
            appendLine("implicit values:")
            withIndent {
                printCollectionIfNotEmpty(scopeContext.implicitValues, separator = "\n\n", postfix = "\n\n") { implicitValue ->
                    append(renderFrontendIndependentKClassNameOf(implicitValue))
                    appendLine(':')
                    withIndent {
                        appendLine("${KaScopeImplicitValue::scopeIndexInTower.name} = ${implicitValue.scopeIndexInTower}")
                        appendLine("${KaScopeImplicitValue::type.name} = ${renderType(implicitValue.type, printPretty)}")
                        when (implicitValue) {
                            is KaScopeImplicitArgumentValue -> {
                                appendSymbol(KaScopeImplicitArgumentValue::symbol.name, printer, implicitValue.symbol)
                            }

                            is KaScopeImplicitReceiverValue -> {
                                appendSymbol(KaScopeImplicitReceiverValue::ownerSymbol.name, printer, implicitValue.ownerSymbol)

                                if (implicitValue is KaImplicitReceiver) {
                                    appendLine()
                                    appendLine("${KaImplicitReceiver::label.name} = ${implicitValue.label}")
                                }
                            }
                        }
                    }
                }
            }

            appendLine("scopes:")
            withIndent {
                renderScopeContext(scopeContext, printer, printPretty, fullyPrintScope)
            }

            if (scopeContext.possibleSmartCasts.isNotEmpty()) {
                appendLine("possible smart casts:")
                withIndent {
                    printCollection(scopeContext.possibleSmartCasts, separator = "\n\n") { smartCast ->
                        appendSmartCastSource(KaSmartCastPossibility::source.name, smartCast.source, printer)
                        append(KaSmartCastPossibility::isStable.name).append(" = ").append(smartCast.isStable.toString()).appendLine()
                        append(KaSmartCastPossibility::smartCastTypes.name).appendLine(":")
                        printCollection(smartCast.smartCastTypes, separator = "\n") { type ->
                            withIndent {
                                append(renderType(type, printPretty))
                            }
                        }
                    }
                }
            }
        }
    }

    context(_: KaSession)
    private fun appendSmartCastSource(propertyName: String, source: KaSmartCastSource, printer: PrettyPrinter): Unit = with(printer) {
        append(propertyName).appendLine(":")
        withIndent {
            appendSymbol(KaSmartCastSource::symbol.name, printer, source.symbol)
            appendLine()
            source.dispatchReceiver?.let { dispatchReceiver ->
                withIndent { appendSmartCastSource(KaSmartCastSource::dispatchReceiver.name, dispatchReceiver, printer) }
            }
            source.extensionReceiver?.let { extensionReceiver ->
                withIndent { appendSmartCastSource(KaSmartCastSource::extensionReceiver.name, extensionReceiver, printer) }
            }
            append(KaSmartCastSource::originalType.name)
                .append(" = ")
                .append(renderType(source.originalType, printPretty = true))
                .appendLine()
        }
    }

    context(_: KaSession)
    private fun appendSymbol(propertyName: String, printer: PrettyPrinter, symbol: KaSymbol): Unit = with(printer) {
        appendLine("$propertyName = ${renderFrontendIndependentKClassNameOf(symbol)}:")
        withIndent {
            append(stringRepresentation(symbol))
        }
    }

    context(_: KaSession)
    fun renderForTests(
        scope: KaScope,
        printer: PrettyPrinter,
        printPretty: Boolean,
        additionalSymbolInfo: context(KaSession) (KaSymbol) -> String? = { null }
    ) {
        renderScopeMembers(scope, printer, printPretty, additionalSymbolInfo)
    }

    context(_: KaSession)
    private fun renderType(
        type: KaType,
        printPretty: Boolean
    ): String = prettyPrint {
        if (printPretty) {
            prettyPrintTypeRenderer.renderType(useSiteSession, type, this)
        } else {
            append(debugRenderer.renderType(type))
        }
    }

    context(_: KaSession)
    private fun renderScopeContext(
        scopeContext: KaScopeContext,
        printer: PrettyPrinter,
        printPretty: Boolean,
        fullyPrintScope: (KaScopeKind) -> Boolean,
    ) {
        for (scopeWithKind in scopeContext.scopes) {
            renderForTests(scopeWithKind.scope, scopeWithKind.kind, printer, printPretty, fullyPrintScope)
            printer.appendLine()
        }
    }

    context(_: KaSession)
    private fun renderForTests(
        scope: KaScope,
        scopeKind: KaScopeKind,
        printer: PrettyPrinter,
        printPretty: Boolean,
        fullyPrintScope: (KaScopeKind) -> Boolean,
    ) {
        with(printer) {
            appendLine("${scopeKind::class.simpleName}, index = ${scopeKind.indexInTower}")

            if (!fullyPrintScope(scopeKind)) {
                return
            }

            withIndent {
                renderScopeMembers(scope, printer, printPretty) { null }
            }
        }
    }

    @Suppress("DEPRECATION")
    context(_: KaSession)
    private fun renderScopeMembers(
        scope: KaScope,
        printer: PrettyPrinter,
        printPretty: Boolean,
        additionalSymbolInfo: context(KaSession) (KaSymbol) -> String?,
    ) {
        fun <T : KaSymbol> List<T>.renderAll(
            symbolKind: String,
            renderPrettySymbol: context(KaSession) (T) -> String,
        ) = with(printer) {
            appendLine("$symbolKind: $size")
            withIndent {
                forEach {
                    appendLine(
                        if (printPretty) {
                            renderPrettySymbol(it)
                        } else {
                            debugRenderer.render(it)
                        }
                    )
                    additionalSymbolInfo(it)?.let {
                        withIndent { appendLine(it) }
                    }
                }
            }
        }

        val packageSymbols = scope.getPackageSymbols().sortedBy { it.fqName.asString() }.toList()
        assertEquals(
            packageSymbols.map { it.fqName },
            scope.packages().map { it.fqName }.sortedBy { it.asString() }.toList(),
            "`packages()` and `getPackageSymbols()` must return the same packages",
        )
        packageSymbols.renderAll("packages") { prettyRenderPackage(it) }
        scope.classifiers.toList().renderAll("classifiers") { prettyRenderDeclaration(it) }
        scope.callables.toList().renderAll("callables") { prettyRenderDeclaration(it) }
        scope.constructors.toList().renderAll("constructors") { prettyRenderDeclaration(it) }
    }

    @Suppress("DEPRECATION")
    private fun prettyRenderPackage(symbol: KaPackageSymbol): String =
        symbol.fqName.asString()

    context(_: KaSession)
    private fun prettyRenderDeclaration(symbol: KaDeclarationSymbol): String =
        symbol.render(prettyPrintSymbolRenderer)

    private val debugRenderer = KaDebugRenderer()

    private val prettyPrintSymbolRenderer = KaDeclarationRendererForSource.WITH_QUALIFIED_NAMES.with {
        annotationRenderer = annotationRenderer.with { annotationFilter = KaRendererAnnotationsFilter.NONE }
        modifiersRenderer = modifiersRenderer.with {
            keywordsRenderer = keywordsRenderer.with { keywordFilter = KaRendererKeywordFilter.NONE }
        }
    }

    private val prettyPrintTypeRenderer = KaTypeRendererForSource.WITH_QUALIFIED_NAMES.with {
        errorTypeRenderer = KaErrorTypeRenderer.WITH_ERROR_MESSAGE
    }
}

/**
 * Render the names contained in the scope, provided by [KaScope.getPossibleClassifierNames] and [KaScope.getPossibleCallableNames].
 * Scope tests should not forget checking contained names, as they're a public part of the [KaScope] API.
 *
 * Note: Many scopes wouldn't work correctly if the contained name sets were broken, as these names are often the basis for the search.
 * But this is not a good reason for a lack of tests, as the scope implementation is not forced to use these name sets internally, and
 * the contained names are still part of the public API.
 */
fun PrettyPrinter.renderNamesContainedInScope(scope: KaScopeLike) {
    appendLine("Classifier names:")
    withIndent {
        renderSortedNames(scope.getPossibleClassifierNames())
    }
    appendLine()

    appendLine("Callable names:")
    withIndent {
        renderSortedNames(scope.getPossibleCallableNames())
    }
}

private fun PrettyPrinter.renderSortedNames(names: Set<Name>) {
    names.sorted().forEach { appendLine(it.toString()) }
}
